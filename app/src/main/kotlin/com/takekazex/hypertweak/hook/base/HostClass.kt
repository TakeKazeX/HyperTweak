package com.takekazex.hypertweak.hook.base

/**
 * The R8 boundary for host class names that the module also bundles (`kotlin.*`, `kotlinx.*`,
 * `androidx.*`).
 *
 * Release R8 renames the module's own copies of those libraries. It also rewrites a class-name
 * literal that reaches `Class.forName` or a `Class#getName` comparison to the renamed copy, so a
 * lookup in the host's loader asks for a name like `z12` and fails. Passing the name through these
 * methods keeps it a plain argument: `proguard-rules.pro` pins this class, so R8 never inlines it
 * into a caller where the literal would meet the reflection call again. Member-name strings used
 * on the returned class stay intact too, because R8 cannot tell which class it is.
 *
 * Host-only names (`com.android.*`, `com.miui.*`, ...) need no boundary, but may use it.
 */
object HostClass {
    /** `Class.forName(name, false, loader)` for a host class name. */
    @JvmStatic
    fun forName(name: String, loader: ClassLoader?): Class<*> = Class.forName(name, false, loader)

    /** Whether [type] is the class named [name]. */
    @JvmStatic
    fun isNamed(type: Class<*>, name: String): Boolean = type.name == name

    /** Whether [types] are exactly the classes named [names], in order. */
    @JvmStatic
    fun namesMatch(types: Array<out Class<*>>, vararg names: String): Boolean =
        types.size == names.size && types.indices.all { types[it].name == names[it] }
}
