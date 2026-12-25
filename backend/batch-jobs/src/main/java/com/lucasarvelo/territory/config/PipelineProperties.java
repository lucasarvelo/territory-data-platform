package com.lucasarvelo.territory.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Pipeline configuration, env-friendly via Spring Boot relaxed binding. */
@ConfigurationProperties(prefix = "pipeline")
public class PipelineProperties {

    /** Default trigger source when a job is launched without a {@code trigger} job parameter. */
    private String trigger = "MANUAL";

    /** When true, platform-api triggers a refresh on startup if the mart is empty. */
    private boolean autorunOnStartup = false;

    /** When false, POST /api/pipeline/refresh returns 403 (SCDF-only deployments). */
    private boolean allowManualRefresh = true;

    private final Sources sources = new Sources();

    public String getTrigger() {
        return trigger;
    }

    public void setTrigger(String trigger) {
        this.trigger = trigger;
    }

    public boolean isAutorunOnStartup() {
        return autorunOnStartup;
    }

    public void setAutorunOnStartup(boolean autorunOnStartup) {
        this.autorunOnStartup = autorunOnStartup;
    }

    public boolean isAllowManualRefresh() {
        return allowManualRefresh;
    }

    public void setAllowManualRefresh(boolean allowManualRefresh) {
        this.allowManualRefresh = allowManualRefresh;
    }

    public Sources getSources() {
        return sources;
    }

    public static class Sources {

        /** {@code snapshot} (bundled curated gzip files) or {@code live} (public endpoints). */
        private String mode = "snapshot";

        /** Directory containing the curated snapshots. Supports {@code classpath:} and {@code file:} (or plain paths). */
        private String snapshotDir = "classpath:samples";

        private String populationUrl = "https://www.ine.es/jaxiT3/files/t/csv_bdsc/29005.csv";

        private String companiesUrl = "https://www.ine.es/jaxiT3/files/t/csv_bdsc/4721.csv";

        private String fuelUrl = "https://energia.serviciosmin.gob.es/ServiciosRESTCarburantes/PreciosCarburantes/EstacionesTerrestres/";

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public boolean isLive() {
            return "live".equalsIgnoreCase(mode == null ? "" : mode.trim());
        }

        public String getSnapshotDir() {
            return snapshotDir;
        }

        public void setSnapshotDir(String snapshotDir) {
            this.snapshotDir = snapshotDir;
        }

        public String getPopulationUrl() {
            return populationUrl;
        }

        public void setPopulationUrl(String populationUrl) {
            this.populationUrl = populationUrl;
        }

        public String getCompaniesUrl() {
            return companiesUrl;
        }

        public void setCompaniesUrl(String companiesUrl) {
            this.companiesUrl = companiesUrl;
        }

        public String getFuelUrl() {
            return fuelUrl;
        }

        public void setFuelUrl(String fuelUrl) {
            this.fuelUrl = fuelUrl;
        }
    }
}
