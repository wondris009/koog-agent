package cz.sg.cz.sg.apexridge.model

data class ProductBrief(
    val sku: String,
    val name: String,
    val category: HardwareType,
    val specs: String
)