/**
 * indigoLedger.ts — "The Financial Atelier" design tokens.
 * Supplement to src/theme/index.ts — these are the refined token values
 * from the Stitch Indigo Ledger design system.
 *
 * Rule: use these for colours not covered by the existing src/theme/index.ts palette.
 * Where both files define the same semantic token, prefer the refined value below
 * when the visual requires the Indigo Ledger precision.
 */
export const ilColors = {
  // Indigo Ledger surface hierarchy (M3/Figma tokens)
  background:           '#f7f9fb',  // global canvas
  surfaceContainerLow:  '#f2f4f6',  // wells, grouped sections
  surfaceContainerHigh: '#e6e8ea',  // elevated wells
  surfaceLowest:        '#ffffff',  // primary card surface

  // Indigo Ledger primary (refined)
  primary:        '#3525cd',  // deep indigo — hero gradient start, accent
  primaryContainer:'#4f46e5', // indigo-600 — hero gradient end

  // Indigo Ledger on-surface
  onSurface:            '#191c1e',  // primary text
  onSurfaceVariant:    '#464555',  // secondary text

  // Indigo Ledger outline / neutral
  outline:       '#777587',   // icons, captions (matches text-secondary region)
  outlineVariant:'#c7c4d8',  // dividers, muted elements

  // Indigo Ledger error (M3 material error)
  error:          '#ba1a1a',
  errorContainer: '#ffdad6',
} as const
