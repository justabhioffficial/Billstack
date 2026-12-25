/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      colors: {
        brand: {
          50: '#ecfdf5',
          100: '#d1fae5',
          200: '#a7f3d0',
          500: '#10b981',
          600: '#059669', // Primary emerald action button
          700: '#047857',
          900: '#064e3b',
        },
        navy: {
          950: '#0b172a',
          900: '#0f1f38', // Midnight navy sidebar
          800: '#162947', // Subtle sidebar divider/hover
          700: '#1e3a5f', // Chart navy
          heading: '#0f2544', // Deep navy headings
        },
        gold: {
          100: '#f7f1e3',
          500: '#c59b43', // Muted gold chart & accent
          600: '#a88232',
        },
        surface: '#f5f7fa', // Cool off-white background
        card: '#ffffff',
      },
      fontFamily: {
        sans: ['Inter', 'IBM Plex Sans', 'system-ui', '-apple-system', 'BlinkMacSystemFont', 'Segoe UI', 'Roboto', 'sans-serif'],
      },
    },
  },
  plugins: [],
}
