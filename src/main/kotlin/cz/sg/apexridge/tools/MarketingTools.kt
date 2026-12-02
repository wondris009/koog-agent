package cz.sg.apexridge.tools

import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.annotations.Tool
import ai.koog.agents.core.tools.reflect.ToolSet
import cz.sg.apexridge.model.HardwareType
import cz.sg.apexridge.model.HardwareType.HARDWARE
import cz.sg.apexridge.model.HardwareType.OBLECENI
import java.io.File

@LLMDescription("Nástroje pro ukládání marketingových podkladů a čtení technických specifikací")
class MarketingTools(private val outputDir: File) : ToolSet {

    @Volatile
    var savedAssetCount: Int = 0
        private set

    fun hasSavedAsset(): Boolean = savedAssetCount > 0

    @Tool
    @LLMDescription("Uloží vygenerovaný marketingový dokument do souboru ve formátu Markdown.")
    fun saveMarketingAsset(
        @LLMDescription("Název souboru bez cesty, např. 'bunda-summit-web.md'") fileName: String,
        @LLMDescription("Obsah dokumentu v Markdownu") content: String
    ): String {
        if (content.isBlank()) {
            return "CHYBA: Parametr 'content' nesmí být prázdný. Vygeneruj kompletní Markdown obsah kampaně a zavolej 'saveMarketingAsset' znovu."
        }
        // Bezpečnostní pojistka proti path traversal (např. ../../etc/passwd)
        val safeName = File(fileName).name
        val targetFile = File(outputDir, safeName)
        targetFile.parentFile.mkdirs()
        targetFile.writeText(content)
        savedAssetCount++

        return "Soubor '$safeName' byl úspěšně uložen (${content.length} znaků)."
    }

    @Tool
    @LLMDescription("Vrátí komunikační a positioningová pravidla značky pro danou kategorii vybavení.")
    fun getPricingGuidelines(
        @LLMDescription("Kategorie produktu: OBLECENI, HARDWARE, LANA") category: HardwareType
    ): String {
        return when (category) {
            OBLECENI -> "Prémiový segment: zdůrazňuj doživotní záruku a opravitelný servis, nikdy nekomunikuj slevy."
            HARDWARE -> "Technický segment: zaměř se na certifikace UIAA/CE, nízkou hmotnost a odolnost v mrazu."
            else -> "Standardní outdoorová komunikace zaměřená na bezpečnost a spolehlivost."
        }
    }
}
