import { defineConfig } from 'vitest/config';

// Separate from vite.config.js so unit tests don't start the desktop-data plugin.
export default defineConfig({
  test: {
    include: ['test/unit/**/*.test.js'],
    environment: 'node',
  },
});
