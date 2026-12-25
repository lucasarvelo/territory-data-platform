#!/usr/bin/env python3
"""Fetch live Spanish open-data sources, curate/filter them and write bundled snapshots.

Sources:
  * INE table 29005 (population by municipality)   - CC BY 4.0
  * INE table 4721  (companies by municipality)    - CC BY 4.0
  * MITECO fuel station prices REST endpoint       - Spanish public-sector reuse policy

Python standard library only. Outputs gzipped snapshot files + manifest.json in
``data/samples`` by default. The Java batch jobs read those files in snapshot mode
(``PIPELINE_SOURCES_MODE=snapshot``, the default) or fetch the same live URLs in
live mode.

Usage:
    python3 scripts/refresh-sample-data.py
    python3 scripts/refresh-sample-data.py --population-file /tmp/29005.csv ...
"""

from __future__ import annotations

import argparse
import csv
import gzip
import io
import json
import os
import re
import sys
import tempfile
import unicodedata
import urllib.request
from datetime import datetime, timezone

SOURCES = {
    "population": {
        "name": "Population by municipality",
        "dataset": "INE table 29005 (Municipios;Sexo;Periodo;Total)",
        "sourceUrl": "https://www.ine.es/jaxiT3/files/t/csv_bdsc/29005.csv",
        "license": "INE, CC BY 4.0",
        "attribution": "Instituto Nacional de Estadística (INE), table 29005, CC BY 4.0",
        "file": "population.csv.gz",
    },
    "companies": {
        "name": "Companies by municipality and CNAE group",
        "dataset": "INE table 4721 (Totales Territoriales;Provincias;Municipios;Grupos CNAE;Periodo;Total)",
        "sourceUrl": "https://www.ine.es/jaxiT3/files/t/csv_bdsc/4721.csv",
        "license": "INE, CC BY 4.0",
        "attribution": "Instituto Nacional de Estadística (INE), table 4721, CC BY 4.0",
        "file": "companies.csv.gz",
    },
    "fuel": {
        "name": "Fuel station prices",
        "dataset": "MITECO Precios Carburantes - Estaciones Terrestres",
        "sourceUrl": "https://energia.serviciosmin.gob.es/ServiciosRESTCarburantes/PreciosCarburantes/EstacionesTerrestres/",
        "license": "Spanish public-sector information reuse (MITECO)",
        "attribution": "Ministerio para la Transición Ecológica y el Reto Demográfico (MITECO), Precios de Carburantes",
        "file": "fuel-stations.json.gz",
    },
}

# MITECO uses some traditional/historical municipality names that differ from the
# current INE official names. The map is applied to the normalized station name
# before matching against INE names in the same province.
MUNICIPALITY_ALIASES = {
    "palma de mallorca": "palma",
    "mahon": "mao",
    "santa eulalia del rio": "santa eularia des riu",
    "calonge": "calonge i sant antoni",
    "castell platja d aro": "castell d aro platja d aro i s agar",
    "roda de bara": "roda de bera",
    "puig": "puig de santa maria el",
    "real de gandia": "real de gandia el",
    "torre del campo": "torredelcampo",
    "egues": "valle de egues eguesibar",
    "corrales": "corrales del vino",
    "masalaves": "massalaves",
}


def log(message: str) -> None:
    print(message, file=sys.stderr, flush=True)


def now_iso() -> str:
    return datetime.now(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")


def fetch_to(url: str, dest: str, accept: str | None = None) -> None:
    headers = {"User-Agent": "territory-data-platform-sample-refresh/1.0"}
    if accept:
        headers["Accept"] = accept
    req = urllib.request.Request(url, headers=headers)
    log(f"GET {url}")
    with urllib.request.urlopen(req, timeout=300) as resp, open(dest, "wb") as out:
        while True:
            chunk = resp.read(1024 * 1024)
            if not chunk:
                break
            out.write(chunk)
    log(f"  saved {dest} ({os.path.getsize(dest):,} bytes)")


def parse_number(text: str | None) -> int | None:
    text = (text or "").strip().replace(".", "")
    if not text or not text.isdigit():
        return None
    return int(text)


def parse_decimal(text: str | None) -> float | None:
    text = (text or "").strip()
    if not text:
        return None
    try:
        if "," in text:
            return float(text.replace(".", "").replace(",", "."))
        return float(text)
    except ValueError:
        return None


def normalize_name(name: str) -> str:
    text = unicodedata.normalize("NFKD", name).encode("ascii", "ignore").decode().lower()
    return re.sub(r"[^a-z0-9]+", " ", text).strip()


def name_variants(name: str) -> list[str]:
    """Return normalized matching variants for bilingual / slash-separated names."""
    raw = name.strip()
    variants: list[str] = []

    def add(value: str) -> None:
        if value and value not in variants:
            variants.append(value)

    full = normalize_name(raw)
    add(full)
    if full in MUNICIPALITY_ALIASES:
        add(MUNICIPALITY_ALIASES[full])
    if "/" in raw:
        parts = [part.strip() for part in raw.split("/") if part.strip()]
        for part in parts:
            add(normalize_name(part))
        if len(parts) > 1:
            add(normalize_name(" ".join(reversed(parts))))
            add(" ".join(sorted(normalize_name(p) for p in parts)))
        # "Valle de Egüés/Eguesibar" style: first part may contain the base name
        for part in parts:
            add(normalize_name(part.rsplit(" ", 1)[0]))
    if "," in raw:
        # "Puig de Santa Maria, el" -> "el puig de santa maria"
        left, right = raw.split(",", 1)
        add(normalize_name(f"{right} {left}"))
    return variants


def download_or_reuse(spec: dict, file_override: str | None, tmpdir: str, accept: str | None) -> str:
    if file_override:
        log(f"Using local source file for {spec['file']}: {file_override}")
        return file_override
    dest = os.path.join(tmpdir, spec["file"].replace(".gz", "") + ".raw")
    fetch_to(spec["sourceUrl"], dest, accept=accept)
    return dest


# --------------------------------------------------------------------------- #
# INE population (table 29005)
# --------------------------------------------------------------------------- #
def curate_population(path: str) -> dict:
    raw_rows = 0
    latest_year: int | None = None
    candidates: dict[str, dict] = {}

    with open(path, "r", encoding="utf-8-sig", newline="") as handle:
        reader = csv.DictReader(handle, delimiter=";")
        required = {"Municipios", "Sexo", "Periodo", "Total"}
        if not reader.fieldnames or not required.issubset(set(reader.fieldnames)):
            raise ValueError(f"Unexpected population CSV header: {reader.fieldnames}")
        for row in reader:
            raw_rows += 1
            if (row.get("Sexo") or "").strip() != "Total":
                continue
            period = (row.get("Periodo") or "").strip()
            if not period.isdigit():
                continue
            year = int(period)
            label = (row.get("Municipios") or "").strip()
            if not label:
                continue
            if latest_year is None or year > latest_year:
                latest_year = year
                candidates = {}
            if year != latest_year:
                continue
            key = label.split(" ", 1)[0]
            candidates[key] = row

    if latest_year is None:
        raise ValueError("No population rows found")

    rows: list[tuple[str, str, int, int]] = []
    skipped = 0
    for key in sorted(candidates):
        raw = candidates[key]
        label = raw["Municipios"].strip()
        if " " not in label:
            skipped += 1
            continue
        code, name = label.split(" ", 1)
        code = code.strip()
        name = name.strip()
        population = parse_number(raw.get("Total"))
        if len(code) != 5 or not code.isdigit() or not name or population is None:
            skipped += 1
            continue
        rows.append((code, name, latest_year, population))

    return {
        "rows": rows,
        "year": latest_year,
        "rawRowCount": raw_rows,
        "candidateRowCount": len(candidates),
        "rowCount": len(rows),
        "skippedRowCount": skipped,
    }


# --------------------------------------------------------------------------- #
# INE companies (table 4721)
# --------------------------------------------------------------------------- #
def curate_companies(path: str) -> dict:
    raw_rows = 0
    malformed = 0
    latest_year: int | None = None
    candidates: dict[str, list[str]] = {}

    with open(path, "r", encoding="utf-8-sig", newline="") as handle:
        reader = csv.reader(handle, delimiter=";")
        header = next(reader, None)
        if not header or len(header) != 6:
            raise ValueError(f"Unexpected companies CSV header: {header}")
        for row in reader:
            raw_rows += 1
            if len(row) != 6:
                malformed += 1
                continue
            municipio = row[2].strip()
            if not municipio:
                continue
            if row[3].strip() != "Total":
                continue
            period = row[4].strip()
            if not period.isdigit():
                malformed += 1
                continue
            year = int(period)
            if latest_year is not None and year < latest_year:
                continue
            if latest_year is None or year > latest_year:
                latest_year = year
                candidates = {}
            candidates[municipio.split(" ", 1)[0]] = row

    if latest_year is None:
        raise ValueError("No companies rows found")

    rows: list[tuple[str, str, str, int, int]] = []
    skipped = malformed
    for key in sorted(candidates):
        row = candidates[key]
        municipio = row[2].strip()
        provincia = row[1].strip()
        if " " not in municipio:
            skipped += 1
            continue
        code, name = municipio.split(" ", 1)
        code, name = code.strip(), name.strip()
        companies = parse_number(row[5])
        if len(code) != 5 or not code.isdigit() or not name or not provincia or companies is None:
            skipped += 1
            continue
        rows.append((code, name, provincia, latest_year, companies))

    return {
        "rows": rows,
        "year": latest_year,
        "rawRowCount": raw_rows,
        "candidateRowCount": len(candidates),
        "rowCount": len(rows),
        "skippedRowCount": skipped,
        "malformedRowCount": malformed,
    }


# --------------------------------------------------------------------------- #
# Municipality matching for MITECO stations
# --------------------------------------------------------------------------- #
def build_municipality_lookup(population_rows, company_rows) -> tuple[dict[tuple[str, str], str], set[str]]:
    lookup: dict[tuple[str, str], str] = {}
    codes: set[str] = set()
    # Population first (all municipalities), then companies fills any gaps.
    for code, name, _year, _pop in population_rows:
        codes.add(code)
        for variant in name_variants(name):
            lookup.setdefault((code[:2], variant), code)
    for code, name, _province, _year, _companies in company_rows:
        codes.add(code)
        for variant in name_variants(name):
            lookup.setdefault((code[:2], variant), code)
    return lookup, codes


def resolve_municipality(station: dict, lookup: dict[tuple[str, str], str], codes: set[str]) -> str | None:
    raw_id = (station.get("IDMunicipio") or "").strip()
    if len(raw_id) == 5 and raw_id.isdigit() and raw_id in codes:
        return raw_id
    province_code = (station.get("IDProvincia") or "").strip().zfill(2)
    name = (station.get("Municipio") or "").strip()
    if not province_code or not name:
        return None
    for variant in name_variants(name):
        code = lookup.get((province_code, variant))
        if code:
            return code
    return None


# --------------------------------------------------------------------------- #
# MITECO fuel stations
# --------------------------------------------------------------------------- #
def curate_fuel(path: str, lookup: dict[tuple[str, str], str], codes: set[str], source_url: str) -> dict:
    with open(path, "r", encoding="utf-8") as handle:
        payload = json.load(handle)
    fecha = payload.get("Fecha")
    stations_raw = payload.get("ListaEESSPrecio") or []
    stations: list[dict] = []
    matched = 0
    for item in stations_raw:
        code = resolve_municipality(item, lookup, codes)
        if code:
            matched += 1
        lat = parse_decimal(item.get("Latitud"))
        lon = parse_decimal(item.get("Longitud (WGS84)"))
        stations.append(
            {
                "id": str(item.get("IDEESS") or "").strip(),
                "brand": (item.get("Rótulo") or "").strip() or None,
                "address": (item.get("Dirección") or "").strip() or None,
                "town": (item.get("Localidad") or "").strip() or None,
                "municipality": (item.get("Municipio") or "").strip() or None,
                "municipalityCode": code,
                "province": (item.get("Provincia") or "").strip() or None,
                "provinceCode": (item.get("IDProvincia") or "").strip().zfill(2) or None,
                "postalCode": (item.get("C.P.") or "").strip() or None,
                "latitude": lat,
                "longitude": lon,
                "dieselA": parse_decimal(item.get("Precio Gasoleo A")),
                "petrol95": parse_decimal(item.get("Precio Gasolina 95 E5")),
                "saleType": (item.get("Tipo Venta") or "").strip() or None,
                "schedule": (item.get("Horario") or "").strip() or None,
            }
        )
    stations.sort(key=lambda s: (len(s["id"]), s["id"]))
    return {
        "fecha": fecha,
        "fetchedAt": now_iso(),
        "sourceUrl": source_url,
        "stationCount": len(stations),
        "matchedMunicipalityCount": matched,
        "stations": stations,
    }


# --------------------------------------------------------------------------- #
# Writers
# --------------------------------------------------------------------------- #
def write_gzip_csv(path: str, header: list[str], rows) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with gzip.open(path, "wt", encoding="utf-8", newline="") as out:
        writer = csv.writer(out, lineterminator="\n")
        writer.writerow(header)
        writer.writerows(rows)


def write_gzip_json(path: str, payload: dict) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with gzip.open(path, "wt", encoding="utf-8") as out:
        json.dump(payload, out, ensure_ascii=False, separators=(",", ":"))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", default=os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "data", "samples"))
    parser.add_argument("--population-file", help="Reuse a local copy of INE 29005 CSV instead of downloading")
    parser.add_argument("--companies-file", help="Reuse a local copy of INE 4721 CSV instead of downloading")
    parser.add_argument("--fuel-file", help="Reuse a local copy of MITECO stations JSON instead of downloading")
    args = parser.parse_args()

    fetched_at = now_iso()
    out_dir = os.path.abspath(args.out)
    os.makedirs(out_dir, exist_ok=True)

    with tempfile.TemporaryDirectory(prefix="tdp-refresh-") as tmpdir:
        pop_path = download_or_reuse(SOURCES["population"], args.population_file, tmpdir, None)
        companies_path = download_or_reuse(SOURCES["companies"], args.companies_file, tmpdir, None)
        fuel_path = download_or_reuse(SOURCES["fuel"], args.fuel_file, tmpdir, "application/json")

        log("Curating INE population (table 29005)...")
        population = curate_population(pop_path)
        log(
            f"  candidates={population['candidateRowCount']:,} kept={population['rowCount']:,} "
            f"skipped={population['skippedRowCount']:,} year={population['year']}"
        )

        log("Curating INE companies (table 4721)...")
        companies = curate_companies(companies_path)
        log(
            f"  candidates={companies['candidateRowCount']:,} kept={companies['rowCount']:,} "
            f"skipped={companies['skippedRowCount']:,} year={companies['year']}"
        )

        lookup, codes = build_municipality_lookup(population["rows"], companies["rows"])

        log("Curating MITECO fuel stations...")
        fuel = curate_fuel(fuel_path, lookup, codes, SOURCES["fuel"]["sourceUrl"])
        log(
            f"  stations={fuel['stationCount']:,} matched_to_ine_municipality={fuel['matchedMunicipalityCount']:,}"
        )

        write_gzip_csv(
            os.path.join(out_dir, "population.csv.gz"),
            ["municipality_code", "municipality_name", "year", "population"],
            population["rows"],
        )
        write_gzip_csv(
            os.path.join(out_dir, "companies.csv.gz"),
            ["municipality_code", "municipality_name", "province", "year", "companies"],
            companies["rows"],
        )
        write_gzip_json(os.path.join(out_dir, "fuel-stations.json.gz"), fuel)

        manifest = {
            "generatedAt": now_iso(),
            "mode": "curated-snapshot",
            "note": "Curated sample snapshots generated from live public sources; counts reflect the source on the fetch date.",
            "sources": [
                {
                    "key": "population",
                    **SOURCES["population"],
                    "fetchedAt": fetched_at,
                    "year": population["year"],
                    "rawRowCount": population["rawRowCount"],
                    "candidateRowCount": population["candidateRowCount"],
                    "rowCount": population["rowCount"],
                    "skippedRowCount": population["skippedRowCount"],
                    "filter": "Sexo=Total; latest Periodo; blank/non-numeric Total rows skipped",
                },
                {
                    "key": "companies",
                    **SOURCES["companies"],
                    "fetchedAt": fetched_at,
                    "year": companies["year"],
                    "rawRowCount": companies["rawRowCount"],
                    "candidateRowCount": companies["candidateRowCount"],
                    "rowCount": companies["rowCount"],
                    "skippedRowCount": companies["skippedRowCount"],
                    "filter": "Municipios non-empty; Grupos CNAE=Total; latest Periodo; rows published as '.'/blank skipped",
                },
                {
                    "key": "fuel",
                    **SOURCES["fuel"],
                    "fetchedAt": fetched_at,
                    "sourceFecha": fuel["fecha"],
                    "rowCount": fuel["stationCount"],
                    "matchedMunicipalityCount": fuel["matchedMunicipalityCount"],
                    "skippedRowCount": 0,
                    "filter": "All stations kept even with blank prices; municipality resolved to INE code by province + normalized name",
                },
            ],
        }
        with open(os.path.join(out_dir, "manifest.json"), "w", encoding="utf-8") as handle:
            json.dump(manifest, handle, ensure_ascii=False, indent=2)
            handle.write("\n")

    log(f"Wrote snapshots to {out_dir}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
