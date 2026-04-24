/** @type {import('tailwindcss').Config} */
module.exports = {
  content: ['./app/**/*.{js,jsx,ts,tsx}', './src/**/*.{js,jsx,ts,tsx}'],
  presets: [require('nativewind/preset')],
  theme: {
    extend: {
      colors: {
        primary:            '#4F46E5',
        'primary-light':    '#818CF8',
        'primary-dark':     '#3730A3',
        background:         '#F8FAFC',
        surface:            '#FFFFFF',
        'surface-variant':  '#F1F5F9',
        text:               '#1E293B',
        'text-secondary':   '#64748B',
        'text-muted':      '#94A3B8',
        border:             '#E2E8F0',
        success:            '#10B981',
        'success-bg':       '#D1FAE5',
        warning:            '#F59E0B',
        'warning-bg':       '#FEF3C7',
        error:              '#EF4444',
        'error-bg':         '#FEE2E2',

        // Indigo Ledger surface hierarchy
        'surface-lowest':          '#ffffff',
        'surface-container-low':   '#f2f4f6',
        'surface-container-high':  '#e6e8ea',
        'surface-container':       '#eceef0',
        // Indigo Ledger primary (refined deep indigo)
        'indigo':                 '#3525cd',
        'indigo-container':       '#4f46e5',
        // Indigo Ledger text
        'on-surface':             '#191c1e',
        'on-surface-variant':     '#464555',
        'outline':               '#777587',
        'outline-variant':       '#c7c4d8',
        // Indigo Ledger error
        'il-error':              '#ba1a1a',
        'il-error-container':    '#ffdad6',
      },
    },
  },
  future: { hoverOnlyWhenSupported: true },
}
