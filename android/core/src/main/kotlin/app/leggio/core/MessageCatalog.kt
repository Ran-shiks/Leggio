package app.leggio.core

import app.leggio.core.model.Message
import java.util.Properties

/** Turns a [Message] into text using the `messages/<lang>.properties` resource. */
class MessageCatalog(
    private val texts: Map<String, String>,
) {
    fun format(message: Message): String {
        val template = texts[message.key] ?: return message.key
        return message.args.entries.fold(template) { text, (name, value) -> text.replace("{$name}", value) }
    }

    companion object {
        fun load(language: String = "en"): MessageCatalog {
            val stream =
                MessageCatalog::class.java.getResourceAsStream("/messages/$language.properties")
                    ?: error("no messages for language $language")
            val props = Properties()
            stream.use { props.load(it.reader(Charsets.UTF_8)) }
            return MessageCatalog(props.stringPropertyNames().associateWith { props.getProperty(it) })
        }
    }
}
