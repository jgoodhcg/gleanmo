// Spacedash v1 (.interface-design/system.md). Colors are CSS variables
// defined once in tailwind.css, so light/dark and the palette switch without
// rebuilding. The legacy names below (gray, slate, white, neon-*, dark-*)
// are redirected to Spacedash tokens so pages written before v1 follow the
// theme; new code uses the sd-* names.
const ink = 'var(--sd-ink)';
const sub = 'var(--sd-sub)';
const row = 'var(--sd-row)';
const bg = 'var(--sd-bg)';
const greys = {
  50: ink, 100: ink, 200: ink, 300: ink,
  400: sub, 500: sub, 600: sub,
  700: row, 800: row, 900: bg, 950: bg,
};

const shade = (c) => ({ 300: c, 400: c, 500: c, 600: c });

module.exports = {
  content: [
    './src/**/*',
    // Classes applied from JS are invisible to a scan of src/ alone and get
    // purged. `.is-submitting` (the double-submit guard) is defined in
    // tailwind.css and only ever referenced here.
    './resources/public/js/**/*.js',
  ],
  theme: {
    extend: {
      fontFamily: {
        sans: ['-apple-system', 'BlinkMacSystemFont', '"Segoe UI"', 'Roboto', 'sans-serif'],
        cond: ['"Saira Condensed"', '"Arial Narrow"', 'sans-serif'],
      },
      colors: {
        // Spacedash tokens
        'sd-a1': 'var(--sd-a1)',
        'sd-a2': 'var(--sd-a2)',
        'sd-a3': 'var(--sd-a3)',
        'sd-a4': 'var(--sd-a4)',
        'sd-warn': 'var(--sd-warn)',
        'sd-hl': 'var(--sd-hl)',
        'sd-on': 'var(--sd-on)',
        'sd-a1t': 'var(--sd-a1t)',
        'sd-a2t': 'var(--sd-a2t)',
        'sd-a3t': 'var(--sd-a3t)',
        'sd-a4t': 'var(--sd-a4t)',
        'sd-warnt': 'var(--sd-warnt)',
        'sd-bg': bg,
        'sd-ink': ink,
        'sd-sub': sub,
        'sd-row': row,
        'sd-tint': 'var(--sd-tint)',
        'sd-well': 'var(--sd-well)',

        // Legacy names, redirected (see header comment)
        white: ink,
        // Status hues used as text: warn for errors and overdue, palette
        // accents for the rest.
        red: shade('var(--sd-warnt)'),
        rose: shade('var(--sd-warnt)'),
        orange: shade('var(--sd-warnt)'),
        yellow: shade('var(--sd-a4t)'),
        green: shade('var(--sd-a3t)'),
        gray: greys,
        slate: greys,
        'neon-gold': 'var(--sd-a1t)',
        'neon-amber': 'var(--sd-a4t)',
        'neon-azure': 'var(--sd-a3t)',
        'neon-cyan': 'var(--sd-a3t)',
        'neon-lime': 'var(--sd-a3t)',
        'neon-violet': 'var(--sd-a2t)',
        'neon-pink': 'var(--sd-a2t)',
        'dark-bg': bg,
        'dark-surface': 'var(--sd-well)',
        'dark-border': row,
        'dark-text': ink,
        'dark-text-secondary': sub,
      },
    },
  },
  plugins: [
    require('@tailwindcss/forms'),
  ],
}
