// SPDX-FileCopyrightText: 2026 Kim Daniel Geisthardt
// SPDX-License-Identifier: GPL-3.0-or-later
package app.keyrook.app

import app.keyrook.core.backup.BackupPolicy
import app.keyrook.core.settings.BackupSettingsDocument
import app.keyrook.core.settings.SettingsCodec
import app.keyrook.core.settings.SettingsDocument
import app.keyrook.core.settings.WindowGeometry
import java.nio.file.*
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

internal enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** [HIGH] replaces the light or dark colours with the high-contrast palette of [HighContrastPalette]. */
internal enum class ContrastMode { STANDARD, HIGH }

/**
 * Which window events lock the vault: [FOCUS_LOSS] locks on focus loss and minimizing, [MINIMIZE] on minimizing only,
 * [NEVER] on neither. Operating-system session/sleep notifications and the inactivity deadline lock under every policy.
 */
internal enum class WindowLockPolicy { FOCUS_LOSS, MINIMIZE, NEVER }

/** Inactivity deadlines in minutes. The longer ones suit all-day work in other windows; operating-system lock events still lock at once. */
internal val LOCK_MINUTE_CHOICES = listOf(1, 2, 5, 10, 15, 30, 60, 120, 240, 480)
internal val CLIPBOARD_SECOND_CHOICES = listOf(5L, 10L, 20L, 30L, 60L, 120L)

/** Interface scale in percent, applied to all sizes and text on top of the operating system's own scaling. */
internal val UI_SCALE_CHOICES = listOf(90, 100, 115, 130, 150)
internal const val DEFAULT_UI_SCALE = 100

internal data class StoredBackup(val folder: Path, val policy: BackupPolicy, val enabled: Boolean)

/**
 * Non-secret preferences only. Vault, backup and word-list paths are metadata; passwords, key-file contents and vault content
 * never enter here. A key-file path is kept only for a vault whose user chose to remember it at unlock ([keyFiles]).
 */
internal data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val inactivityMinutes: Int = 5,
    val clipboardSeconds: Long = 20,
    val lastVaultPath: Path? = null,
    val backups: Map<String, StoredBackup> = emptyMap(),
    val language: AppLanguage = AppLanguage.SYSTEM,
    val windowLock: WindowLockPolicy = WindowLockPolicy.MINIMIZE,
    /** Off unless the user enabled it; read once at start, so a change applies from the next start. */
    val checkUpdatesOnStart: Boolean = false,
    /** Last main-window geometry; null until the window was first saved. Checked against the connected screens at start. */
    val window: WindowGeometry? = null,
    /** Last generator preset, options and passphrase word-list path; never generated values or word-list content. */
    val generator: GeneratorPreferences = GeneratorPreferences(),
    /** One of [UI_SCALE_CHOICES]; applied immediately to the whole window and its dialogs. */
    val uiScale: Int = DEFAULT_UI_SCALE,
    val contrast: ContrastMode = ContrastMode.STANDARD,
    /** Key-file path per vault path, only for vaults where the user opted in; reveals where the second factor lives. */
    val keyFiles: Map<String, Path> = emptyMap(),
) {
    fun backupFor(vault: Path): StoredBackup? = backups[vaultKey(vault)]

    fun keyFileFor(vault: Path): Path? = keyFiles[vaultKey(vault)]

    /** Remembers [keyFile] for [vault], or forgets it when null. The most recently remembered vaults win when the map is full. */
    fun withKeyFile(vault: Path, keyFile: Path?): AppSettings {
        val key = vaultKey(vault)
        val others = (keyFiles - key).entries.map { it.toPair() }
        val entries = if (keyFile == null) others else others + (key to keyFile.toAbsolutePath().normalize())
        return copy(keyFiles = entries.takeLast(MAX_KEY_FILE_VAULTS).toMap())
    }

    /** The most recently configured vaults win when the bounded map is full. */
    fun withBackup(vault: Path, backup: StoredBackup): AppSettings {
        val key = vaultKey(vault)
        return copy(backups = ((backups - key).entries.map { it.toPair() } + (key to backup)).takeLast(MAX_BACKUP_VAULTS).toMap())
    }

    fun toDocument() = SettingsDocument(
        theme = theme.name, language = language.name, inactivityMinutes = inactivityMinutes, clipboardSeconds = clipboardSeconds,
        windowLock = windowLock.name, lastVaultPath = lastVaultPath?.toString(),
        backups = backups.mapValues { (_, value) ->
            BackupSettingsDocument(value.folder.toString(), value.policy.latest, value.policy.daily, value.enabled)
        },
        updateCheck = if (checkUpdatesOnStart) UPDATE_CHECK_ON_START else UPDATE_CHECK_MANUAL,
        window = window?.toDocument(),
        generator = generator.toDocument(),
        uiScale = uiScale, contrast = contrast.name,
        keyFiles = keyFiles.mapValues { (_, value) -> value.toString() },
    )

    companion object {
        const val MAX_BACKUP_VAULTS = 64
        const val MAX_KEY_FILE_VAULTS = 64
        const val UPDATE_CHECK_ON_START = "ON_START"
        const val UPDATE_CHECK_MANUAL = "MANUAL"
        private const val MAX_PATH_LENGTH = 4096

        /** Every value is checked against the UI's choices; anything else falls back to its default. */
        fun fromDocument(document: SettingsDocument): AppSettings {
            val defaults = AppSettings()
            val backups = document.backups.entries.mapNotNull { (key, value) ->
                val vault = storedPath(key)?.takeIf { vaultKey(it) == key } ?: return@mapNotNull null
                val folder = storedPath(value.folder) ?: return@mapNotNull null
                val policy = try { BackupPolicy(value.latest, value.daily) } catch (_: IllegalArgumentException) { return@mapNotNull null }
                vaultKey(vault) to StoredBackup(folder, policy, value.enabled)
            }.takeLast(MAX_BACKUP_VAULTS).toMap()
            val keyFiles = document.keyFiles.entries.mapNotNull { (key, value) ->
                val vault = storedPath(key)?.takeIf { vaultKey(it) == key } ?: return@mapNotNull null
                vaultKey(vault) to (storedPath(value) ?: return@mapNotNull null)
            }.takeLast(MAX_KEY_FILE_VAULTS).toMap()
            return AppSettings(
                theme = ThemeMode.entries.find { it.name == document.theme } ?: defaults.theme,
                inactivityMinutes = document.inactivityMinutes?.takeIf { it in LOCK_MINUTE_CHOICES } ?: defaults.inactivityMinutes,
                clipboardSeconds = document.clipboardSeconds?.takeIf { it in CLIPBOARD_SECOND_CHOICES } ?: defaults.clipboardSeconds,
                lastVaultPath = storedPath(document.lastVaultPath),
                backups = backups,
                language = AppLanguage.entries.find { it.name == document.language } ?: defaults.language,
                windowLock = WindowLockPolicy.entries.find { it.name == document.windowLock } ?: defaults.windowLock,
                // Only the exact enabling value turns automatic checks on; missing and unknown values keep them off.
                checkUpdatesOnStart = document.updateCheck == UPDATE_CHECK_ON_START,
                window = WindowGeometry.fromDocument(document.window),
                generator = GeneratorPreferences.fromDocument(document.generator, storedPath(document.generator?.wordListPath)),
                uiScale = document.uiScale?.takeIf { it in UI_SCALE_CHOICES } ?: defaults.uiScale,
                contrast = ContrastMode.entries.find { it.name == document.contrast } ?: defaults.contrast,
                keyFiles = keyFiles,
            )
        }

        private fun storedPath(value: String?): Path? {
            if (value == null || value.isEmpty() || value.length > MAX_PATH_LENGTH || '\u0000' in value) return null
            val path = try { Path.of(value) } catch (_: InvalidPathException) { return null }
            return path.takeIf { it.isAbsolute }?.normalize()
        }
    }
}

internal fun vaultKey(path: Path): String = path.toAbsolutePath().normalize().toString()

/**
 * Records where the vault lives and, only when the user opted in, which key file opened it. A null [keyFile] forgets any key file
 * remembered for this vault, so unticking the option or unlocking without a key file removes it from the settings.
 */
internal fun rememberUnlockedPath(settings: SettingsStore, vault: Path, keyFile: Path? = null) {
    settings.update { it.copy(lastVaultPath = vault.toAbsolutePath().normalize()).withKeyFile(vault, keyFile) }
}

/**
 * Plaintext settings file with owner-only permissions, replaced atomically. A null directory keeps
 * preferences in memory only. Unreadable files are ignored without inspecting or reporting their content.
 *
 * Changes apply in memory at once; the file is written on a single writer thread so no caller, in particular the
 * UI thread, waits for the disk. Writes run in order and the newest settings win: a change made while an older one
 * waits replaces it, and only the newest settings are written. [flush] waits for pending writes, as on exit.
 */
internal class SettingsStore(private val directory: Path?) {
    private var current = load()
    // Guarded by this: the newest settings not yet written and who to tell if writing them fails.
    private var pending: AppSettings? = null
    private val failureHandlers = mutableListOf<() -> Unit>()
    @Volatile private var lastWriteSucceeded = true

    @Synchronized fun current(): AppSettings = current

    /**
     * Applies the change in memory and schedules writing it. [onWriteFailure] runs on the writer thread when the
     * write that includes this change fails; the change then still applies until the application ends.
     */
    fun update(onWriteFailure: () -> Unit = {}, change: (AppSettings) -> AppSettings) {
        synchronized(this) {
            val next = AppSettings.fromDocument(change(current).toDocument())
            if (next == current) return
            current = next
            if (directory == null) return
            failureHandlers += onWriteFailure
            val scheduled = pending != null
            pending = next
            if (scheduled) return
        }
        writer.execute(::writePending)
    }

    /**
     * Waits up to [timeoutMillis] for the writes scheduled so far; returns whether they finished and the last one
     * succeeded. Settings kept in memory only always count as written.
     */
    fun flush(timeoutMillis: Long = 5_000): Boolean {
        if (directory == null) return true
        val done = FutureTask {}
        writer.execute(done)
        return try { done.get(timeoutMillis, TimeUnit.MILLISECONDS); lastWriteSucceeded } catch (_: Exception) { false }
    }

    private fun writePending() {
        val (settings, handlers) = synchronized(this) {
            val next = pending ?: return
            pending = null
            (next to failureHandlers.toList()).also { failureHandlers.clear() }
        }
        lastWriteSucceeded = try { write(settings); true } catch (_: Exception) { false }
        if (!lastWriteSucceeded) handlers.forEach { handler -> val _ = runCatching { handler() } }
    }

    private fun load(): AppSettings {
        val file = directory?.resolve(FILE_NAME) ?: return AppSettings()
        return try {
            val bytes = readTransfer(file, SettingsCodec.MAX_BYTES)
            SettingsCodec.decode(bytes)?.let(AppSettings::fromDocument) ?: AppSettings()
        } catch (_: Exception) { AppSettings() }
    }

    private fun write(settings: AppSettings) {
        val folder = directory ?: return
        val posix = Files.getFileAttributeView(folder, PosixFileAttributeView::class.java) != null
        if (!Files.isDirectory(folder)) {
            if (posix) Files.createDirectories(folder, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            else Files.createDirectories(folder)
        }
        val temporary = folder.resolve("$FILE_NAME.${UUID.randomUUID()}.tmp")
        try {
            writePrivateFile(temporary, SettingsCodec.encode(settings.toDocument()))
            Files.move(temporary, folder.resolve(FILE_NAME), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (failure: Exception) {
            try { Files.deleteIfExists(temporary) } catch (deleteFailure: Exception) { failure.addSuppressed(deleteFailure) }
            throw failure
        }
    }

    companion object {
        const val FILE_NAME = "settings.json"

        /** One writer for all stores; a daemon, so a pending write never keeps the application alive after [flush]. */
        private val writer by lazy {
            Executors.newSingleThreadExecutor { Thread(it, "settings-writer").apply { isDaemon = true } }
        }

        fun platform(): SettingsStore = SettingsStore(
            platformSettingsDirectory(System.getProperty("os.name").orEmpty(), System::getenv, System.getProperty("user.home")))

        fun platformSettingsDirectory(osName: String, environment: (String) -> String?, home: String?): Path? {
            fun absolute(value: String?): Path? = value?.takeIf { it.isNotBlank() }
                ?.let { try { Path.of(it) } catch (_: InvalidPathException) { null } }?.takeIf { it.isAbsolute }
            val os = osName.lowercase()
            return when {
                os.startsWith("windows") -> absolute(environment("APPDATA"))?.resolve("Keyrook")
                os.startsWith("mac") -> absolute(home)?.resolve("Library")?.resolve("Application Support")?.resolve("Keyrook")
                else -> (absolute(environment("XDG_CONFIG_HOME")) ?: absolute(home)?.resolve(".config"))?.resolve("keyrook")
            }
        }
    }
}
