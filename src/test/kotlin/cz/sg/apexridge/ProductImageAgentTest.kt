package cz.sg.apexridge

import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.prompt.Prompt
import ai.koog.prompt.dsl.ModerationResult
import ai.koog.prompt.executor.clients.anthropic.AnthropicModels
import ai.koog.prompt.executor.clients.anthropic.AnthropicParams
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.LLMChoice
import ai.koog.prompt.message.Message
import ai.koog.prompt.message.MessagePart
import ai.koog.prompt.message.ResponseMetaInfo
import ai.koog.prompt.streaming.StreamFrame
import cz.sg.apexridge.model.AnthropicProviderConfig
import cz.sg.apexridge.tools.ImageGenerationTools
import cz.sg.apexridge.tools.MarketingTools
import cz.sg.apexridge.tools.ProductImageType
import cz.sg.apexridge.tools.SkillScriptTools
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProductImageAgentTest {

    private class FakeSvgExecutor(
        private val responseTextToReturn: String,
    ) : PromptExecutor() {
        val capturedPrompts = mutableListOf<Prompt>()
        val capturedModels = mutableListOf<LLModel>()

        override suspend fun execute(
            prompt: Prompt,
            model: LLModel,
            tools: List<ToolDescriptor>,
        ): Message.Assistant {
            capturedPrompts.add(prompt)
            capturedModels.add(model)
            return Message.Assistant(
                parts = listOf(MessagePart.Text(responseTextToReturn)),
                metaInfo = ResponseMetaInfo.Empty,
            )
        }

        override suspend fun executeMultipleChoices(
            prompt: Prompt,
            model: LLModel,
            tools: List<ToolDescriptor>,
        ): LLMChoice = emptyList()

        override fun executeStreaming(
            prompt: Prompt,
            model: LLModel,
            tools: List<ToolDescriptor>,
        ): Flow<StreamFrame> = emptyFlow()

        override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult =
            ModerationResult(isHarmful = false, categories = emptyMap())

        override fun close() {}
    }

    private class ScriptedToolAgentExecutor(
        private val responses: MutableList<Message.Assistant>,
    ) : PromptExecutor() {
        override suspend fun execute(
            prompt: Prompt,
            model: LLModel,
            tools: List<ToolDescriptor>,
        ): Message.Assistant = responses.removeFirst()

        override suspend fun executeMultipleChoices(
            prompt: Prompt,
            model: LLModel,
            tools: List<ToolDescriptor>,
        ): LLMChoice = emptyList()

        override fun executeStreaming(
            prompt: Prompt,
            model: LLModel,
            tools: List<ToolDescriptor>,
        ): Flow<StreamFrame> = emptyFlow()

        override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult =
            ModerationResult(isHarmful = false, categories = emptyMap())

        override fun close() {}
    }

    @Test
    fun `ImageGenerationTools saves small and detail SVG images using Anthropic params`() = runBlocking {
        val tempDir = Files.createTempDirectory("apexridge-img-test").toFile()
        try {
            val imagesDir = File(tempDir, "AR-001/images")
            val smallSvg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><rect width="512" height="512" fill="#f5f5f5"/></svg>"""
            val detailSvg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1280 720"><path d="M0 720 L400 200 L800 720 Z" fill="#1e293b"/></svg>"""
            val fakeExecutors = ArrayDeque(listOf(FakeSvgExecutor(smallSvg), FakeSvgExecutor(detailSvg)))
            val recordedExecutors = mutableListOf<FakeSvgExecutor>()

            val tools = ImageGenerationTools(
                imagesDir = imagesDir,
                imageModel = AnthropicModels.Haiku_4_5,
                promptExecutorFactory = {
                    fakeExecutors.removeFirst().also { recordedExecutors.add(it) }
                },
            )

            val smallResult = tools.generateProductImage(
                fileName = "../../AR-001-small.png",
                imageType = ProductImageType.SMALL,
                imagePrompt = "Clean studio thumbnail of alpine hardshell jacket",
            )
            val detailResult = tools.generateProductImage(
                fileName = "AR-001-detail.svg",
                imageType = ProductImageType.DETAIL,
                imagePrompt = "High-detail alpine jacket technical illustration in snowy ridge",
            )

            assertTrue(smallResult.contains("images/AR-001-small.svg"))
            assertTrue(detailResult.contains("images/AR-001-detail.svg"))

            val smallFile = File(imagesDir, "AR-001-small.svg")
            val detailFile = File(imagesDir, "AR-001-detail.svg")
            assertTrue(smallFile.isFile)
            assertTrue(detailFile.isFile)
            assertEquals(smallSvg, smallFile.readText())
            assertEquals(detailSvg, detailFile.readText())

            assertEquals(AnthropicModels.Haiku_4_5, recordedExecutors[0].capturedModels.single())
            val smallPrompt = recordedExecutors[0].capturedPrompts.single()
            assertIs<AnthropicParams>(smallPrompt.params)
            val smallSystemText = smallPrompt.messages.first().parts.filterIsInstance<MessagePart.Text>().joinToString { it.text }
            assertTrue(smallSystemText.contains("viewBox=\"0 0 512 512\""))

            val detailPrompt = recordedExecutors[1].capturedPrompts.single()
            assertIs<AnthropicParams>(detailPrompt.params)
            val detailSystemText = detailPrompt.messages.first().parts.filterIsInstance<MessagePart.Text>().joinToString { it.text }
            assertTrue(detailSystemText.contains("viewBox=\"0 0 1280 720\""))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `ImageGenerationTools extracts SVG from fenced markdown response`() = runBlocking {
        val tempDir = Files.createTempDirectory("apexridge-svg-fence-test").toFile()
        try {
            val rawSvg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><circle cx="256" cy="256" r="120"/></svg>"""
            val fencedResponse = """
                Here is the SVG illustration:
                ```svg
                $rawSvg
                ```
            """.trimIndent()
            val executor = FakeSvgExecutor(fencedResponse)
            val imagesDir = File(tempDir, "images")
            val tools = ImageGenerationTools(
                imagesDir = imagesDir,
                promptExecutorFactory = { executor },
            )

            tools.generateProductImage(
                fileName = "AR-002-small.svg",
                imageType = ProductImageType.SMALL,
                imagePrompt = "Ice axe minimalist icon",
            )

            val savedFile = File(imagesDir, "AR-002-small.svg")
            assertTrue(savedFile.isFile)
            assertEquals(rawSvg, savedFile.readText())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `createProductImageAgent and createMarketingAgent produce product folder with images and validated MD`() = runBlocking {
        val tempDir = Files.createTempDirectory("apexridge-e2e-test").toFile()
        try {
            val productDir = File(tempDir, "AR-001").apply { mkdirs() }
            val imagesDir = File(productDir, "images")
            val imageTools = ImageGenerationTools(
                imagesDir = imagesDir,
                imageModel = AnthropicModels.Haiku_4_5,
                promptExecutorFactory = {
                    FakeSvgExecutor("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><rect width="512" height="512"/></svg>""")
                },
            )

            val imageAgentExecutor = ScriptedToolAgentExecutor(
                mutableListOf(
                    Message.Assistant(
                        parts = listOf(
                            MessagePart.Tool.Call(
                                id = "call-img-1",
                                tool = "generateProductImage",
                                args = buildJsonObject {
                                    put("fileName", "AR-001-small.svg")
                                    put("imageType", "SMALL")
                                    put("imagePrompt", "Minimalist studio thumbnail of alpine jacket")
                                },
                            ),
                            MessagePart.Tool.Call(
                                id = "call-img-2",
                                tool = "generateProductImage",
                                args = buildJsonObject {
                                    put("fileName", "AR-001-detail.svg")
                                    put("imageType", "DETAIL")
                                    put("imagePrompt", "Detailed alpine jacket in high mountain environment")
                                },
                            ),
                        ),
                        metaInfo = ResponseMetaInfo.Empty,
                    ),
                    Message.Assistant(
                        parts = listOf(MessagePart.Text("Vygenerovány obrázky images/AR-001-small.svg a images/AR-001-detail.svg")),
                        metaInfo = ResponseMetaInfo.Empty,
                    ),
                )
            )

            val imageAgent = createProductImageAgent(
                imageTools = imageTools,
                providerConfig = AnthropicProviderConfig(),
                apiKey = "test-key",
                promptExecutor = imageAgentExecutor,
            )

            val imageAgentOutput = imageAgent.run("Vygeneruj 2 obrázky pro AR-001")
            assertTrue(imageAgentOutput.contains("AR-001-small.svg"))
            assertTrue(File(imagesDir, "AR-001-small.svg").isFile)
            assertTrue(File(imagesDir, "AR-001-detail.svg").isFile)

            val markdownContent = """
                # Bunda Summit Pro 3L (AR-001)

                ![Bunda Summit Pro 3L - náhled](images/AR-001-small.svg)

                ## E-shop popisek
                Lehká třívrstvá bunda do náročných horských podmínek.

                - Gore-Tex Pro
                - Hmotnost 420g
                - Vodní sloupec 28 000 mm

                ![Bunda Summit Pro 3L - detailní pohled](images/AR-001-detail.svg)

                ## Sociální sítě

                ### Instagram
                Na hřebeni rozhoduje každý gram. #ApexRidgeGear #Horolezectvi

                ### LinkedIn
                Konstrukce z třívrstvého laminátu pro maximální životnost a opravitelnost.

                ### Facebook
                Vyrazte do hor s jistotou. Podívejte se na novou kolekci na našem e-shopu!
            """.trimIndent()

            val marketingExecutor = ScriptedToolAgentExecutor(
                mutableListOf(
                    Message.Assistant(
                        parts = listOf(
                            MessagePart.Tool.Call(
                                id = "call-md-1",
                                tool = "saveMarketingAsset",
                                args = buildJsonObject {
                                    put("fileName", "AR-001-kampan.md")
                                    put("content", markdownContent)
                                },
                            ),
                        ),
                        metaInfo = ResponseMetaInfo.Empty,
                    ),
                    Message.Assistant(
                        parts = listOf(MessagePart.Text("Kampaň uložena do AR-001-kampan.md")),
                        metaInfo = ResponseMetaInfo.Empty,
                    ),
                )
            )

            val marketingAgent = createMarketingAgent(
                tools = MarketingTools(productDir),
                providerConfig = AnthropicProviderConfig(),
                apiKey = "test-key",
                promptExecutor = marketingExecutor,
            )

            marketingAgent.run("Vytvoř kampaň pro AR-001")

            val savedMd = File(productDir, "AR-001-kampan.md")
            assertTrue(savedMd.isFile)
            val savedText = savedMd.readText()
            assertTrue(savedText.indexOf("images/AR-001-small.svg") < savedText.indexOf("## E-shop popisek"))
            assertTrue(savedText.contains("images/AR-001-detail.svg"))

            val skillTools = SkillScriptTools(
                skillsRootDir = File("./skills"),
                outputDir = productDir,
            )
            val validationResult = skillTools.executeSkillScript(
                skillName = "apexridge-campaign-writer",
                scriptRelativePath = "scripts/check_campaign.py",
                outputFileName = "AR-001-kampan.md",
            )
            assertTrue(validationResult.startsWith("VALIDACE OK"), "Unexpected validation result: $validationResult")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `createMarketingAgent and SkillScriptTools support includeImages false without images`() = runBlocking {
        val tempDir = Files.createTempDirectory("apexridge-no-img-test").toFile()
        try {
            val productDir = File(tempDir, "AR-003").apply { mkdirs() }
            val markdownWithoutImages = """
                # Lano Glacier Dry 9.2mm (AR-003)

                ## E-shop popisek
                Lehké horolezecké lano s trojitou impregnací do náročných horských výstupů.

                - Trojitá impregnace UIAA Dry
                - Délka 60 m
                - Pádový faktor 1.77

                ## Sociální sítě

                ### Instagram
                Lehkost a jistota v každém metru ledu. #ApexRidgeGear #Climbing

                ### LinkedIn
                Trojitá impregnace prodlužuje životnost opletu i v mrazivých podmínkách.

                ### Facebook
                Vyrazte do hor s novým lanem Glacier Dry. Objednávejte na našem e-shopu!
            """.trimIndent()

            val recordedPrompts = mutableListOf<Prompt>()
            val marketingExecutor = object : PromptExecutor() {
                private val responses = ArrayDeque(
                    listOf(
                        Message.Assistant(
                            parts = listOf(
                                MessagePart.Tool.Call(
                                    id = "call-md-noimg",
                                    tool = "saveMarketingAsset",
                                    args = buildJsonObject {
                                        put("fileName", "AR-003-kampan.md")
                                        put("content", markdownWithoutImages)
                                    },
                                ),
                            ),
                            metaInfo = ResponseMetaInfo.Empty,
                        ),
                        Message.Assistant(
                            parts = listOf(MessagePart.Text("Kampaň uložena bez obrázků.")),
                            metaInfo = ResponseMetaInfo.Empty,
                        ),
                    )
                )

                override suspend fun execute(
                    prompt: Prompt,
                    model: LLModel,
                    tools: List<ToolDescriptor>,
                ): Message.Assistant {
                    recordedPrompts.add(prompt)
                    return responses.removeFirst()
                }

                override suspend fun executeMultipleChoices(
                    prompt: Prompt,
                    model: LLModel,
                    tools: List<ToolDescriptor>,
                ): LLMChoice = emptyList()

                override fun executeStreaming(
                    prompt: Prompt,
                    model: LLModel,
                    tools: List<ToolDescriptor>,
                ): Flow<StreamFrame> = emptyFlow()

                override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult =
                    ModerationResult(isHarmful = false, categories = emptyMap())

                override fun close() {}
            }

            val marketingAgent = createMarketingAgent(
                tools = MarketingTools(productDir),
                providerConfig = AnthropicProviderConfig(),
                apiKey = "test-key",
                promptExecutor = marketingExecutor,
                includeImages = false,
            )

            marketingAgent.run("Vytvoř kampaň pro AR-003")

            val systemText = recordedPrompts.first().messages.first().parts
                .filterIsInstance<MessagePart.Text>()
                .joinToString { it.text }
            assertTrue(systemText.contains("nevkládej žádné obrázky"))
            assertTrue(!File(productDir, "images").exists())

            val savedMd = File(productDir, "AR-003-kampan.md")
            assertTrue(savedMd.isFile)
            assertTrue(!savedMd.readText().contains("images/"))

            val noImageSkillTools = SkillScriptTools(
                skillsRootDir = File("./skills"),
                outputDir = productDir,
                includeImages = false,
            )
            val noImageValidation = noImageSkillTools.executeSkillScript(
                skillName = "apexridge-campaign-writer",
                scriptRelativePath = "scripts/check_campaign.py",
                outputFileName = "AR-003-kampan.md",
            )
            assertTrue(noImageValidation.startsWith("VALIDACE OK"), "Unexpected validation result: $noImageValidation")

            val withImageSkillTools = SkillScriptTools(
                skillsRootDir = File("./skills"),
                outputDir = productDir,
                includeImages = true,
            )
            val withImageValidation = withImageSkillTools.executeSkillScript(
                skillName = "apexridge-campaign-writer",
                scriptRelativePath = "scripts/check_campaign.py",
                outputFileName = "AR-003-kampan.md",
            )
            assertTrue(withImageValidation.contains("VALIDACE SELHALA"), "Expected failure when images required: $withImageValidation")

            File(productDir, "AR-003-with-img.md").writeText(
                markdownWithoutImages + "\n\n![Lano](images/AR-003-small.svg)\n"
            )
            val unexpectedImageValidation = noImageSkillTools.executeSkillScript(
                skillName = "apexridge-campaign-writer",
                scriptRelativePath = "scripts/check_campaign.py",
                outputFileName = "AR-003-with-img.md",
            )
            assertTrue(
                unexpectedImageValidation.contains("VALIDACE SELHALA"),
                "Expected failure when images are disabled but present: $unexpectedImageValidation",
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `createMarketingAgent continues when LLM emits intermediate text before saving markdown`() = runBlocking {
        val tempDir = Files.createTempDirectory("apexridge-noimg-retry-test").toFile()
        try {
            val productDir = File(tempDir, "AR-001")
            val markdownWithoutImages = """
                # Bunda Summit Pro 3L (AR-001)

                ## E-shop popisek
                Odolná třívrstvá bunda do extrémních horských podmínek.

                - Gore-Tex Pro
                - Hmotnost 420g

                ## Sociální sítě

                ### Instagram
                Lehká ochrana na hřebeni. #ApexRidgeGear

                ### LinkedIn
                Třívrstvý laminát s důrazem na dlouhou životnost a opravitelnost.

                ### Facebook
                Vyrazte do hor s jistotou. Objednávejte na našem e-shopu!
            """.trimIndent()

            val marketingExecutor = ScriptedToolAgentExecutor(
                mutableListOf(
                    Message.Assistant(
                        parts = listOf(MessagePart.Text("Nyní si přečtu skill dokumentaci pro pochopení pravidel.")),
                        metaInfo = ResponseMetaInfo.Empty,
                    ),
                    Message.Assistant(
                        parts = listOf(
                            MessagePart.Tool.Call(
                                id = "call-md-retry",
                                tool = "saveMarketingAsset",
                                args = buildJsonObject {
                                    put("fileName", "AR-001-kampan.md")
                                    put("content", markdownWithoutImages)
                                },
                            ),
                        ),
                        metaInfo = ResponseMetaInfo.Empty,
                    ),
                    Message.Assistant(
                        parts = listOf(MessagePart.Text("Kampaň uložena do AR-001-kampan.md")),
                        metaInfo = ResponseMetaInfo.Empty,
                    ),
                )
            )

            val marketingAgent = createMarketingAgent(
                tools = MarketingTools(productDir),
                providerConfig = AnthropicProviderConfig(),
                apiKey = "test-key",
                promptExecutor = marketingExecutor,
                includeImages = false,
            )

            val output = marketingAgent.run("Vytvoř kampaň pro AR-001")

            assertEquals("Kampaň uložena do AR-001-kampan.md", output)
            val savedMd = File(productDir, "AR-001-kampan.md")
            assertTrue(savedMd.isFile, "Expected AR-001-kampan.md to be saved even after intermediate text message")
            assertTrue(savedMd.readText().contains("## E-shop popisek"))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
