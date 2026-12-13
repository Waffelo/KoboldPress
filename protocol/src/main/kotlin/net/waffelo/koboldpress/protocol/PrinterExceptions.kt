package net.waffelo.koboldpress.protocol

import kotlin.time.Duration

/** Every failure [PrinterClient] reports, so callers can handle them exhaustively. */
sealed class PrinterException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * No usable link: the connection could not be opened, is not open, or was lost (the printer closes it about
 * 20 s after a print; reconnect for the next operation). [cause] is the transport's error, if any.
 */
class PrinterConnectionException(
    message: String,
    cause: Throwable? = null,
) : PrinterException(message, cause)

/** The printer did not answer [command] within [timeout]. The link is closed; reconnect with a new client. */
class PrinterTimeoutException(
    val command: Command,
    val timeout: Duration,
) : PrinterException("no response to ${command.protocolName} within $timeout")

/** The printer answered [command] with a non-zero error byte ([errorCode]); [response] is the full reply. */
class PrinterErrorException(
    val errorCode: ErrorCode,
    val command: Command,
    val response: Frame,
) : PrinterException("${command.protocolName} refused: ${errorCode.protocolName}")

/** The printer answered, but not as the protocol says it should (e.g. a setting was not applied). */
class PrinterProtocolException(
    message: String,
) : PrinterException(message)
