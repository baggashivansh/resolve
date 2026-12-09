import { defineConfig } from "@playwright/test";

export default defineConfig({
  testDir: "./tests",
  workers: 1,
  use: { baseURL: "http://localhost:18080" },
  webServer: {
    command: "../backend/mvnw -f ../backend/pom.xml test-compile spring-boot:test-run -Dspring-boot.run.main-class=testsupport.BrowserLauncher",
    url: "http://localhost:18080/health",
    timeout: 120_000,
    reuseExistingServer: false,
  },
});
