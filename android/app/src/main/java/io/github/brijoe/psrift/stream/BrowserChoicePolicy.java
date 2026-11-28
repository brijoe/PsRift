// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

/** Brand-independent browser eligibility. Installed capability, never a package-name allowlist. */
public final class BrowserChoicePolicy {
    private BrowserChoicePolicy() {}
    public static boolean supportsFinish(boolean enabled, boolean browsableHttpsHandler, boolean customTabsService) {
        return enabled && browsableHttpsHandler && customTabsService;
    }
    public static boolean needsManualReturn(boolean hasSupportedBrowser, boolean useSystemBrowser) {
        return useSystemBrowser || !hasSupportedBrowser;
    }
}
