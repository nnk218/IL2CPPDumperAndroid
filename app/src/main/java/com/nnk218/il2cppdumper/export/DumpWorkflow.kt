package com.nnk218.il2cppdumper.export

import android.content.Context
import android.net.Uri
import com.nnk218.il2cppdumper.maps.MemoryMaps
import com.nnk218.il2cppdumper.maps.MemoryRegion
import com.nnk218.il2cppdumper.parser.ParsePhase
import com.nnk218.il2cppdumper.parser.ParseProgress
import com.nnk218.il2cppdumper.parser.ParseResult
import com.nnk218.il2cppdumper.scan.BinaryDumpResult
import com.nnk218.il2cppdumper.scan.ScanResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Application-level dump workflow: owns the complete operation state and
 * orchestration — process selection input → acquisition (scan/dump) → artifact
 * preparation (stage) → validation → parsing → publish/export. The UI only
 * triggers operations and observes [state]; it never runs the pipeline itself.
 *
 * Create one instance per screen via `remember { DumpWorkflow(context) }` and
 * collect [state] with `collectAsState()`.
 */
class DumpWorkflow(private val context: Context) {

    /**
     * Acquisition source: root memory scan/dump when available, non-root file
     * import otherwise. Resolved lazily on first acquisition so the (possibly
     * blocking) root check never runs during composition.
     */
    private val provider: AcquisitionProvider by lazy { AcquisitionProviders.forContext(context) }

    data class State(
        val scanning: Boolean = false,
        val scanResult: ScanResult? = null,
        val dumpingBin: Boolean = false,
        val binResult: BinaryDumpResult? = null,
        val parsing: Boolean = false,
        val parsePhase: ParsePhase? = null,
        val parseFraction: Float = 0f,
        val parseResult: ParseResult? = null,
        val parseError: String? = null,
        val stagedDir: File? = null,
        val publishedOut: File? = null,
        val lastParsePct: Int = -1,
        val lastParsePhase: ParsePhase? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Acquisition: scan the target process memory for decrypted metadata. */
    suspend fun scanMetadata(pid: Int, outDir: File, anonOnly: Boolean) {
        _state.update { it.copy(scanning = true, scanResult = null) }
        val r = withContext(Dispatchers.IO) { provider.scanMetadata(context, pid, outDir, anonOnly) }
        _state.update { it.copy(scanning = false, scanResult = r) }
    }

    /** Acquisition: dump the mapped libil2cpp.so of the target process. */
    suspend fun dumpBinary(pid: Int, outDir: File) {
        _state.update { it.copy(dumpingBin = true, binResult = null) }
        val r = withContext(Dispatchers.IO) { provider.dumpBinary(context, pid, outDir) }
        _state.update { it.copy(dumpingBin = false, binResult = r) }
    }

    /**
     * Parse pipeline: stage → native parse → publish. Progress and result are
     * written into [state] as they happen.
     */
    suspend fun parse(packageName: String, sourceDir: File, publishDir: File) {
        _state.update {
            it.copy(
                parsing = true, parseError = null, parseResult = null,
                parsePhase = null, parseFraction = 0f,
                lastParsePct = -1, lastParsePhase = null,
                stagedDir = null, publishedOut = null,
            )
        }
        // Validation layer: fail clearly before any parse work on invalid
        // artifacts (metadata magic/version, ELF structure, header tables).
        // Defensive: unreadable artifacts (e.g. root-owned dump files) surface
        // as a parseError instead of crashing the app.
        val validationError = try {
            withContext(Dispatchers.IO) { DumpValidator.validateDir(sourceDir).firstOrNull() }
        } catch (e: Exception) {
            "cannot read dump artifacts: ${e.message ?: e.javaClass.simpleName}"
        }
        if (validationError != null) {
            _state.update { it.copy(parsing = false, parseError = validationError) }
            return
        }
        try {
            val result = withContext(Dispatchers.IO) {
                DumpRunner.parse(
                    context, packageName, sourceDir, publishDir,
                    ParseProgress { phase, fraction ->
                        val pct = (fraction * 100).toInt()
                        val cur = _state.value
                        if (phase != cur.lastParsePhase || pct != cur.lastParsePct) {
                            _state.update {
                                it.copy(parsePhase = phase, parseFraction = fraction,
                                        lastParsePhase = phase, lastParsePct = pct)
                            }
                        }
                    },
                )
            }
            _state.update {
                it.copy(parsing = false, parseResult = result.parseResult,
                        stagedDir = result.stagedDir, publishedOut = result.publishedOut)
            }
        } catch (e: Exception) {
            _state.update { it.copy(parsing = false, parseError = e.message ?: e.javaClass.simpleName) }
        }
    }

    /** Validation: returns the first artifact error, or null when the pair is valid. */
    fun validatePair(sourceDir: File): String? = DumpValidator.validateDir(sourceDir).firstOrNull()

    /** Artifact preparation (non-root import): copy a manual pair into the
     *  app-private IMPORT_PACKAGE dir. Returns an error message or null. */
    suspend fun importPair(metaUri: Uri, binUri: Uri): String? =
        provider.importPair(context, metaUri, binUri)

    /** True when the normalized dump pair already exists in [sourceDir]. */
    fun hasPair(sourceDir: File): Boolean = provider.hasPair(sourceDir)

    /** Load /proc/<pid>/maps; returns (regions, error). */
    suspend fun loadRegions(pid: Int): Pair<List<MemoryRegion>?, String?> {
        return withContext(Dispatchers.IO) {
            try {
                MemoryMaps.readRegions(pid) to null
            } catch (e: Exception) {
                null to (e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Reset all workflow state (e.g. when leaving the screen). */
    fun reset() {
        _state.value = State()
    }
}

internal fun copyUriToFile(context: Context, uri: Uri, dest: File): Boolean {
    return try {
        dest.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out -> input.copyTo(out) }
        } != null
    } catch (_: Exception) {
        false
    }
}
