/** @type {import('tailwindcss').Config} */
export default {
  content: ["./index.html", "./src/**/*.{ts,tsx}"],
  theme: {
    extend: {
      fontFamily: {
        sans: ['"Be Vietnam Pro"', "system-ui", "sans-serif"],
      },
      colors: {
        canvas: "#FFFFFF",
        sidebar: "#F8F8F7",
        surface: {
          DEFAULT: "#FFFFFF",
          low: "#F8F8F7",
          container: "#F0F0EE",
          high: "#EBE8E3",
        },
        line: "#E7E5E4",
        ink: {
          DEFAULT: "#1C1917",
          muted: "#6B625B",
        },
        brand: {
          DEFAULT: "#C85A3F",
          hover: "#B04B32",
          soft: "#FDF3F0",
        },
        ai: {
          DEFAULT: "#2B7A78",
          soft: "#EFF8F7",
        },
      },
    },
  },
  plugins: [],
};
