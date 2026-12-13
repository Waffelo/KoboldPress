package net.waffelo.koboldpress.bluetooth.pairing

/** Name matching for the Canon Zoemini 2 / Ivy 2 family (protocol.md section 1.1). Pure JVM. */
object PrinterNames {
    /** Advertised names look like `Canon (XX:XX) Mini Printer`. */
    const val NAME_REGEX: String = """^Canon\s(.*?)\s(Mini Printer|Instant Camera)$"""

    val pattern: Regex = Regex(NAME_REGEX)

    fun isPrinterName(name: String?): Boolean = name != null && pattern.matches(name)
}
