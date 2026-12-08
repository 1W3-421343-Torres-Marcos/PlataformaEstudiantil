/** @type {import('tailwindcss').Config} */
module.exports = {
  content: ["./src/**/*.{html,ts}"],
  theme: {
    extend: {
      colors: {
        app: "var(--bg-app)",
        panel: "var(--bg-panel)",
        elevated: "var(--bg-elevated)",
        border: {
          DEFAULT: "var(--border-default)"
        },
        ink: {
          primary: "var(--text-primary)",
          secondary: "var(--text-secondary)",
          muted: "var(--text-muted)"
        },
        brand: {
          primary: "var(--brand-primary)",
          "primary-hover": "#4F46E5",
          secondary: "var(--brand-secondary)"
        },
        gamif: {
          xp: "var(--gamif-xp)",
          coins: "var(--gamif-coins)",
          lives: "var(--gamif-lives)",
          badge: "var(--gamif-badge)"
        },
        rank: {
          p90: "var(--rank-p90)",
          neutral: "var(--rank-neutral)",
          p10: "var(--rank-p10)"
        },
        semantic: {
          info: "var(--info)",
          warn: "var(--warn)",
          error: "var(--error)"
        }
      },
      fontFamily: {
        sans: ["'Inter'", "system-ui", "sans-serif"],
        mono: ["'JetBrains Mono'", "ui-monospace", "monospace"]
      }
    }
  },
  plugins: []
};
