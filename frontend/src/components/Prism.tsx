export interface PrismMarkProps {
  size?: number;
  className?: string;
}

/** Faceted prism brand mark from the shared design system (36×36 viewBox, 6 polygons). */
export function PrismMark({ size = 36, className }: PrismMarkProps) {
  return (
    <svg
      className={className}
      width={size}
      height={size}
      viewBox="0 0 36 36"
      aria-hidden="true"
      focusable="false"
    >
      <polygon points="10,3 14,12 2,13" fill="#6A1B9A" />
      <polygon points="10,3 26,3 22,12 14,12" fill="#8429D1" />
      <polygon points="26,3 34,13 22,12" fill="#FAF9F5" />
      <polygon points="14,12 18,20 18,34 2,13" fill="#6A1B9A" />
      <polygon points="22,12 34,13 18,34 18,20" fill="#8429D1" />
      <polygon points="14,12 22,12 18,20" fill="#F5C400" />
    </svg>
  );
}
