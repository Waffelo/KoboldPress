package net.waffelo.koboldpress.protocol

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** Bytes the scripted printer sends back [after] a delay. */
class Reply(
    val bytes: ByteArray,
    val after: Duration = 100.milliseconds,
)

/**
 * In-memory [PrinterTransport] for tests: maps each received command to scripted replies, which are sent on
 * [scope] (use `backgroundScope` with virtual time). Replies can be delayed, split, wrapped in garbage or
 * omitted (to provoke timeouts); the link can be dropped. Single-threaded: use only from `runTest`.
 *
 * Single-use like the Android RFCOMM transport: [connect] works once, [incoming] can be collected once, and a
 * dropped link (peer IO error) does not close the transport by itself.
 */
class ScriptedTransport(
    private val scope: CoroutineScope,
) : PrinterTransport {
    val writes = mutableListOf<Frame>()
    var connectCount = 0
        private set
    var closeCount = 0
        private set
    var activeCollectors = 0
        private set
    var connectFailure: Exception? = null

    /** Makes [connect] suspend forever (until cancelled). */
    var connectHangs = false

    /** Counts [close] calls that ran to the end; [close] suspends once, so a cancelled caller never finishes it. */
    var closeCompleted = 0
        private set
    var writeFailure: Exception? = null

    /** Bytes written that are not command frames, i.e. the image. */
    val raw = java.io.ByteArrayOutputStream()

    /** Image writes block until [close], like a printer that stops reading with the link still up. */
    var rawWritesHang = false
    private val closed = CompletableDeferred<Unit>()

    /** Called after each image chunk with the number of image bytes received so far. */
    var onRaw: ((total: Int) -> Unit)? = null

    private val handlers = mutableMapOf<Int, (Frame) -> List<Reply>>()
    private val link = Channel<ByteArray>(Channel.UNLIMITED)
    private var collected = false

    /** Answers [command] with whatever [handler] returns for the received frame. */
    fun on(
        command: Command,
        handler: (Frame) -> List<Reply>,
    ) {
        handlers[command.code] = handler
    }

    /** Answers [command] with [response] as one chunk after [after]. */
    fun respond(
        command: Command,
        response: Frame,
        after: Duration = 100.milliseconds,
    ) = on(command) { listOf(Reply(response.toBytes(), after)) }

    /** Sends [bytes] now, unprompted. */
    fun push(bytes: ByteArray) {
        link.trySend(bytes)
    }

    /** Ends the incoming stream, like the printer closing the RFCOMM link. */
    fun dropLink(cause: Throwable? = null) {
        link.close(cause)
    }

    override suspend fun connect() {
        check(connectCount == 0 && closeCount == 0) { "single-use transport: connect() called again" }
        connectFailure?.let { throw it }
        if (connectHangs) awaitCancellation()
        connectCount++
    }

    override suspend fun write(bytes: ByteArray) {
        writeFailure?.let { throw it }
        if (bytes.size != Frame.LENGTH || bytes[0] != 0x43.toByte() || bytes[1] != 0x0F.toByte()) {
            if (rawWritesHang) {
                closed.await()
                throw java.io.IOException("socket closed")
            }
            raw.write(bytes)
            onRaw?.invoke(raw.size())
            return
        }
        val frame = Frame.parse(bytes)
        writes += frame
        val replies = handlers[frame.command]?.invoke(frame) ?: return
        val target = link
        scope.launch {
            for (reply in replies) {
                delay(reply.after)
                target.trySend(reply.bytes)
            }
        }
    }

    override fun incoming(): Flow<ByteArray> =
        flow {
            check(!collected) { "single-use transport: incoming() collected twice" }
            collected = true
            val channel = link
            activeCollectors++
            try {
                for (chunk in channel) emit(chunk)
            } finally {
                activeCollectors--
            }
        }

    override suspend fun close() {
        closeCount++
        closed.complete(Unit)
        link.close()
        yield()
        closeCompleted++
    }

    companion object {
        /** A response frame from a Zoemini 2 (product code `0x21`). */
        fun response(
            command: Command,
            payload: ByteArray = ByteArray(0),
            error: Int = 0,
        ) = Frame(FrameKind.RESPONSE, 0x0001, 0x21, command.code, error, payload)

        fun golden(
            group: String,
            name: String,
        ): Frame = Golden.cases(group).single { it.str("name") == name }.frame()

        /** A transport answering like a healthy, idle Zoemini 2 (protocol.md §6 frames). */
        fun zoemini(scope: CoroutineScope): ScriptedTransport =
            ScriptedTransport(scope).apply {
                respond(Command.StartSession, golden("session", "typical"))
                respond(Command.Status, golden("status", "typicalReadyMains"))
                respond(Command.GetInfo, golden("deviceInfo", "navyWhite"))
                val settings = golden("settings", "typical")
                on(Command.Setting) { request ->
                    val payload = settings.payload()
                    if (request.status == 1) payload[0] = request.payload()[0]
                    listOf(Reply(response(Command.Setting, payload).toBytes()))
                }
            }
    }
}
