package com.takekazex.hypertweak.app.functions

import com.takekazex.hypertweak.hook.XposedServiceManager
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsReceipts
import com.takekazex.hypertweak.ui.app.TWEAK_RESTART_SCOPES

/** Hooked processes that own the changed keys, as the framework reports them right now. */
internal class HostProcesses(val current: Set<String>, val outdated: Set<String>)

/** What is known about a saved change beyond the save itself. */
internal class FunctionEffect(val status: String, val detail: String) {
    companion object {
        fun hosts(keys: Set<String>): HostProcesses {
            val targets = RuntimeSettingsGroups.targetsOf(keys)
            val running = XposedServiceManager.runningProcesses().filterKeys { process ->
                RuntimeSettingsGroups.target(process, process in SYSTEM_SERVER) in targets
            }
            return HostProcesses(running.filterValues { it }.keys, running.filterValues { !it }.keys)
        }

        /** [unmet] is the readable list of prerequisites the current configuration does not satisfy. */
        fun of(keys: Set<String>, hosts: HostProcesses, receipts: Map<String, RuntimeSettingsReceipts.Receipt>,
            unmet: String?): FunctionEffect {
            val restart = keys.flatMap { TWEAK_RESTART_SCOPES[it]?.toPackageSet().orEmpty() }.toSortedSet()
            val confirmed = hosts.current.filter { it in receipts }
            val failed = confirmed.filter { receipts.getValue(it).failed.isNotEmpty() }
            val silent = hosts.current - confirmed.toSet()
            val targets = RuntimeSettingsGroups.targetsOf(keys)
            return when {
                failed.isNotEmpty() -> FunctionEffect("failed", "Saved, but applying it failed in ${failed.joinToString()}.")
                unmet != null -> FunctionEffect("inactive", "Saved, but it has no effect until: $unmet.")
                restart.isNotEmpty() -> FunctionEffect("restart_required",
                    "Saved. Takes effect after these apps restart: ${restart.joinToString()}.")
                targets.isEmpty() -> FunctionEffect("saved",
                    "Saved. HyperTweak itself uses it, or the hooked app reads it the next time it needs it.")
                hosts.current.isEmpty() && hosts.outdated.isEmpty() -> FunctionEffect("next_start",
                    "Saved. The affected app is not running and picks it up when it starts.")
                hosts.outdated.isNotEmpty() -> FunctionEffect("unconfirmed",
                    "Saved, but ${hosts.outdated.joinToString()} still runs an older HyperTweak version. Hot reload it from HyperTweak.")
                // The launcher runs a native payload that SystemUI feeds; it is no hooked process and never answers.
                LAUNCHER in targets -> FunctionEffect("unconfirmed",
                    "Saved and passed on to the launcher, which does not report back. Ask the user to check.")
                silent.isNotEmpty() -> FunctionEffect("unconfirmed", "Saved, but no confirmation from ${silent.joinToString()}" +
                    " (background apps confirm once they wake)." +
                    if (confirmed.isEmpty()) "" else " Applied in ${names(confirmed)}.")
                else -> FunctionEffect("applied", "Applied in ${names(confirmed)}. The visible result is not checked.")
            }
        }

        private fun names(processes: List<String>) = processes.take(3).joinToString() +
            if (processes.size > 3) " and ${processes.size - 3} more" else ""

        private const val LAUNCHER = "com.miui.home"
        private val SYSTEM_SERVER = setOf("system_server", "system", "android")
    }
}
