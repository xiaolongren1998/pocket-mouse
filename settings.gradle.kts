pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "PocketMouse"
include(":app")

// TEMP DIAGNOSTIC - remove after investigation
try {
    val diagDir = java.io.File("C:/Users/22286/AppData/Local/Temp")
    val env = System.getenv()
    java.io.File(diagDir, "pm-gradle-env-dump.txt")
        .writeText(env.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}=${it.value}" })

    val probe = StringBuilder()
    probe.appendLine("java.home=" + System.getProperty("java.home"))
    probe.appendLine("envKeys=" + env.keys.size)
    val aapt = java.io.File(
        "C:/Users/22286/.gradle/caches/9.6.0/transforms/5e5fc4d8cd608b053cf2c4f6047b64cb/transformed/aapt2-9.5.0-16666295-windows/aapt2.exe"
    )
    probe.appendLine("aaptExists=" + aapt.exists())
    val p = ProcessBuilder(aapt.absolutePath, "daemon").start()
    val out = StringBuilder()
    val reader = Thread {
        try {
            p.inputStream.bufferedReader().use { r ->
                while (true) {
                    val line = r.readLine() ?: break
                    out.appendLine("OUT:" + line)
                    if (line == "Ready") {
                        try {
                            p.outputStream.write("quit\n\n".toByteArray())
                            p.outputStream.flush()
                        } catch (ignored: Throwable) {
                        }
                    }
                }
            }
        } catch (ignored: Throwable) {
        }
    }
    reader.isDaemon = true
    reader.start()
    val exited = p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)
    if (!exited) {
        p.destroyForcibly()
        probe.appendLine("timedOut=true")
    } else {
        probe.appendLine("exitCode=" + p.exitValue())
    }
    reader.join(1000)
    probe.appendLine("output=" + out.toString().replace("\n", " | "))
    java.io.File(diagDir, "pm-gradle-aapt-probe.txt").writeText(probe.toString())
} catch (t: Throwable) {
    try {
        java.io.File("C:/Users/22286/AppData/Local/Temp/pm-gradle-aapt-probe.txt")
            .writeText("PROBE_ERROR: " + t)
    } catch (ignored: Throwable) {
    }
}
