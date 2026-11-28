package com.takekazex.hypertweak.util.share

private val unsafeApkNameCharacters = Regex("""[\p{Cc}\p{Cf}/\\:*?"<>|]""")

/** A readable, filesystem-safe share name: `Label_version.<extension>`, falling back to the package name. */
fun apkShareFileName(label: String, packageName: String, version: String?, extension: String = "apk"): String {
    fun clean(value: String, limit: Int) = value.replace(unsafeApkNameCharacters, "_")
        .trim { it.isWhitespace() || it == '.' }.take(limit).trimEnd { it.isHighSurrogate() }
    val name = clean(label, 52).ifEmpty { clean(packageName, 52) }.ifEmpty { "application" }
    val versionName = version?.let { clean(it, 24) }.orEmpty()
    return if (versionName.isEmpty()) "$name.$extension" else "${name}_$versionName.$extension"
}
