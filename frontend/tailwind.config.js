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
          50: '#eef7f4',
          100: '#d7ece5',
          200: '#b2dacb',
          500: '#0d946c',
          600: '#087f5b', // Deep Emerald primary action
          700: '#066649', // Dark Emerald hover
          900: '#044733',
        },
        navy: {
          950: '#0d1d2f',
          900: '#14283f', // Midnight Navy sidebar & authority
          800: '#1c3552', // Subtle sidebar hover / divider
          700: '#24466b',
          heading: '#172b4d', // Primary Ink
        },
        ink: '#172b4d',
        surface: '#f5f7fa', // Application background
        subtle: '#f8fafc', // Subtle surface
        card: '#ffffff',
        border: {
          primary: '#dde3ea',
          secondary: '#e8edf2',
        },
        semantic: {
          success: '#16794a',
          warning: '#b7791f',
          error: '#b42318',
          info: '#2457a7',
        },
        gold: {
          100: '#f6f1e6',
          500: '#b18a48', // Muted Gold accent
          600: '#947136',
        },
      },
      fontFamily: {
        sans: ['"IBM Plex Sans"', 'Inter', 'system-ui', '-apple-system', 'BlinkMacSystemFont', 'Segoe UI', 'sans-serif'],
      },
      borderRadius: {
        md: '6px',
        lg: '6px',
      },
    },
  },
  plugins: [],
}
