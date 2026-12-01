package cz.sg.apexridge.tools

import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.annotations.Tool
import ai.koog.agents.core.tools.reflect.ToolSet
import java.io.File
import java.util.concurrent.TimeUnit

@LLMDescription("Bezpečné spouštění validačních skriptů z registrovaných Koog skills")
class SkillScriptTools(
    private val skillsRootDir: File,
    private val outputDir: File,
    private val includeImages: Boolean = true,
) : ToolSet {

    @Tool
    @LLMDescription("Spustí Python skript z konkrétního skillu nad vygenerovaným souborem kampaně v output adresáři.")
    fun executeSkillScript(
        @LLMDescription("Název skillu (adresáře), např. 'apexridge-campaign-writer'") skillName: String,
        @LLMDescription("Relativní cesta ke skriptu uvnitř skillu, např. 'scripts/check_campaign.py'") scriptRelativePath: String,
        @LLMDescription("Název souboru kampaně v output adresáři, např. 'AR-001-kampan.md'") outputFileName: String,
    ): String {
        val canonicalSkillsRoot = skillsRootDir.canonicalFile
        val canonicalSkillDir = File(canonicalSkillsRoot, File(skillName).name).canonicalFile
        val scriptFile = File(canonicalSkillDir, scriptRelativePath).canonicalFile

        if (!scriptFile.toPath().startsWith(canonicalSkillDir.toPath()) ||
            !canonicalSkillDir.toPath().startsWith(canonicalSkillsRoot.toPath())
        ) {
            return "CHYBA: Neplatná cesta ke skriptu mimo adresář skills."
        }
        if (!scriptFile.isFile || scriptFile.extension != "py") {
            return "CHYBA: Skript '$scriptRelativePath' nebyl nalezen nebo není typu .py."
        }

        val safeOutputFile = File(outputDir.canonicalFile, File(outputFileName).name)
        val command = buildList {
            add("python3")
            add(scriptFile.absolutePath)
            if (!includeImages && scriptFile.name == "check_campaign.py") {
                add("--no-images")
            }
            add(safeOutputFile.absolutePath)
        }
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()

        val finished = process.waitFor(15, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            return "CHYBA: Skript vypršel po 15 sekundách."
        }

        val output = process.inputStream.bufferedReader().readText().trim()
        val exitCode = process.exitValue()
        return if (exitCode == 0) {
            output.ifBlank { "Skript proběhl úspěšně (exit code 0)." }
        } else {
            "Skript skončil s chybou (exit code $exitCode): $output"
        }
    }
}
