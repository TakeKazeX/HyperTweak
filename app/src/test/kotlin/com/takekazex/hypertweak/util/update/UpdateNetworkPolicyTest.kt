package com.takekazex.hypertweak.util.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL

class UpdateNetworkPolicyTest {
    private val owner = UpdateNetworkPolicy.REPOSITORY_OWNER
    private val repo = UpdateNetworkPolicy.REPOSITORY_NAME

    @Test
    fun `api requests must stay inside this repository over https`() {
        assertTrue(
            UpdateNetworkPolicy.isAllowedApiUrl(
                "https://api.github.com/repos/$owner/$repo/releases/tags/ci-latest"
            )
        )
        assertFalse(UpdateNetworkPolicy.isAllowedApiUrl("http://api.github.com/repos/$owner/$repo/releases/latest"))
        assertFalse(UpdateNetworkPolicy.isAllowedApiUrl("https://api.github.com/repos/other/repo/releases/latest"))
        assertFalse(UpdateNetworkPolicy.isAllowedApiUrl("https://evil.example/repos/$owner/$repo/releases/latest"))
        assertFalse(UpdateNetworkPolicy.isAllowedApiUrl("not a url"))
    }

    @Test
    fun `an apk download url must be one of this repository's release assets`() {
        val asset = "HyperTweak-v1.8.0-275-release.apk"
        val good = "https://github.com/$owner/$repo/releases/download/v1.8.0/$asset"
        assertTrue(UpdateNetworkPolicy.isAllowedGithubAssetUrl(good, asset))

        // The name inside the URL has to be the asset the metadata named: this is what stops a
        // rewritten release metadata from pointing the download at some other file.
        assertFalse(UpdateNetworkPolicy.isAllowedGithubAssetUrl(good, "Other.apk"))
        // Path traversal in the asset name would escape the release directory.
        assertFalse(UpdateNetworkPolicy.isAllowedGithubAssetUrl(good, "../../etc/passwd"))
        assertFalse(UpdateNetworkPolicy.isAllowedGithubAssetUrl(good, "nested/$asset"))
        // A different host and a different repository are both refused.
        assertFalse(
            UpdateNetworkPolicy.isAllowedGithubAssetUrl(
                "https://objects.githubusercontent.com/$owner/$repo/releases/download/v1.8.0/$asset",
                asset
            )
        )
        assertFalse(
            UpdateNetworkPolicy.isAllowedGithubAssetUrl(
                "https://github.com/attacker/$repo/releases/download/v1.8.0/$asset",
                asset
            )
        )
        assertFalse(UpdateNetworkPolicy.isAllowedGithubAssetUrl(good, "  "))
    }

    @Test
    fun `off-host and cleartext requests are refused in both modes`() {
        assertFalse(
            UpdateNetworkPolicy.isAllowedRequestHost(
                URL("https://evil.example/x"),
                UpdateProxyMode.OFFICIAL,
                null
            )
        )
        // The proxy host is only legitimate when the user actually selected the proxy.
        assertFalse(
            UpdateNetworkPolicy.isAllowedRequestHost(
                URL("https://gh-proxy.com/x"),
                UpdateProxyMode.OFFICIAL,
                null
            )
        )
        assertTrue(
            UpdateNetworkPolicy.isAllowedRequestHost(
                URL("https://gh-proxy.com/x"),
                UpdateProxyMode.THIRD_PARTY,
                null
            )
        )
        assertFalse(
            UpdateNetworkPolicy.isAllowedRequestHost(
                URL("http://github.com/$owner/$repo/releases/download/v1.8.0/x.apk"),
                UpdateProxyMode.OFFICIAL,
                null
            )
        )
    }
}
