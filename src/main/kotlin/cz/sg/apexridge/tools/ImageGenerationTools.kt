package cz.sg.apexridge.tools

import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.annotations.Tool
import ai.koog.agents.core.tools.reflect.ToolSet
import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.clients.anthropic.AnthropicModels
import ai.koog.prompt.executor.clients.anthropic.AnthropicParams
import ai.koog.prompt.executor.llms.all.simpleAnthropicExecutor
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.MessagePart
import cz.sg.common.getClaudeApiKey
import java.io.File

enum class ProductImageType(
    val width: Int,
    val height: Int,
    val aspectRatio: String,
) {
    SMALL(width = 512, height = 512, aspectRatio = "1:1"),
    DETAIL(width = 1280, height = 720, aspectRatio = "16:9"),
}

@LLMDescription("Nástroje pro generování vektorových produktových obrázků (SVG) pomocí modelu Anthropic Claude")
class ImageGenerationTools(
    private val imagesDir: File,
    private val imageModel: LLModel = AnthropicModels.Haiku_4_5,
    private val promptExecutorFactory: () -> PromptExecutor = { simpleAnthropicExecutor(getClaudeApiKey()) },
) : ToolSet {

    @Tool
    @LLMDescription(
        "Vygeneruje vektorový SVG produktový obrázek pomocí Anthropic Claude a uloží jej do složky 'images' daného produktu. " +
                "Použij imageType=SMALL pro malý úvodní náhled na začátek Markdown souboru a imageType=DETAIL pro větší detailní technickou ilustraci."
    )
    suspend fun generateProductImage(
        @LLMDescription("Název souboru obrázku bez cesty, např. 'AR-001-small.svg' nebo 'AR-001-detail.svg'")
        fileName: String,
        @LLMDescription("Typ obrázku: SMALL (malý náhled 1:1) nebo DETAIL (větší detailní ilustrace 16:9)")
        imageType: ProductImageType,
        @LLMDescription("Detailní anglický popis produktu, materiálů, kompozice a vizuálních prvků pro SVG ilustraci")
        imagePrompt: String,
    ): String {
        val requestedName = File(fileName).name
        require(requestedName.isNotBlank()) { "Název souboru obrázku nesmí být prázdný." }

        val svgSystemPrompt = """
            You are an expert technical and product SVG illustrator for outdoor alpine gear brand ApexRidge Gear.
            Generate a clean, valid, self-contained SVG document matching:
            - aspect ratio ${imageType.aspectRatio}
            - viewBox="0 0 ${imageType.width} ${imageType.height}"
            - xmlns="http://www.w3.org/2000/svg"
            Use rich layered vector shapes, gradients, subtle shadows, and crisp technical details appropriate for ${imageType.name}.
            Return ONLY the raw <svg ...>...</svg> markup with no commentary or explanation.
        """.trimIndent()

        val generatedPrompt = prompt(
            id = "claude-svg-${imageType.name.lowercase()}",
            params = AnthropicParams(maxTokens = 8192),
        ) {
            system(svgSystemPrompt)
            user(imagePrompt)
        }

        val executor = promptExecutorFactory()
        val response = try {
            executor.execute(generatedPrompt, imageModel)
        } finally {
            executor.close()
        }

        val rawText = response.parts
            .filterIsInstance<MessagePart.Text>()
            .joinToString("\n") { it.text }
            .trim()

        val svgContent = extractSvg(rawText)
            ?: error("Model '${imageModel.id}' nevrátil platný SVG dokument.")

        val normalizedFileName = normalizeSvgFileName(requestedName)
        imagesDir.mkdirs()
        val targetFile = File(imagesDir, normalizedFileName)
        targetFile.writeText(svgContent, Charsets.UTF_8)

        val byteSize = svgContent.toByteArray(Charsets.UTF_8).size
        return "Obrázek '${normalizedFileName}' (${imageType.name}, ${byteSize} B) byl uložen do 'images/$normalizedFileName'."
    }

    private fun extractSvg(text: String): String? {
        val start = text.indexOf("<svg", ignoreCase = true)
        val end = text.lastIndexOf("</svg>", ignoreCase = true)
        if (start == -1 || end == -1 || end < start) return null
        return text.substring(start, end + "</svg>".length).trim()
    }

    private fun normalizeSvgFileName(requestedName: String): String {
        val baseName = requestedName.substringBeforeLast('.', requestedName)
        return "$baseName.svg"
    }
}
