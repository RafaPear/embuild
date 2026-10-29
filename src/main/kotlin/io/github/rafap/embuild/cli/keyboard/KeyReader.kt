package io.github.rafap.embuild.cli.keyboard

import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.input.enterRawMode
import com.github.ajalt.mordant.terminal.Terminal

/**
 * Lê teclas em raw mode. O raw mode é sempre fechado ao sair do [read],
 * mesmo com exceções. Nunca termines o processo dentro do handler.
 */
class KeyReader(private val terminal: Terminal) {

    /**
     * Chama [handler] para cada tecla reconhecida até este devolver `true`.
     * Teclas desconhecidas e eventos que não são de teclado são ignorados.
     */
    fun read(handler: (Key) -> Boolean) {
        terminal.enterRawMode().use { raw ->
            while (true) {
                val event = raw.readEvent() as? KeyboardEvent ?: continue
                val key = event.toKey() ?: continue
                if (handler(key)) return
            }
        }
    }

    private fun KeyboardEvent.toKey(): Key? {
        val modifiers = Modifiers(
            ctrl = ctrl,
            alt = alt,
            shift = shift,
        )

        return when {
            ctrl && key.equals("c", ignoreCase = true) ->
                Key.Cancel(modifiers)

            else -> when (key) {
                "Escape" -> Key.Escape(modifiers)
                "Enter" -> Key.Enter(modifiers)
                "Backspace" -> Key.Backspace(modifiers)
                "ArrowUp" -> Key.Up(modifiers)
                "ArrowDown" -> Key.Down(modifiers)
                "ArrowLeft" -> Key.Left(modifiers)
                "ArrowRight" -> Key.Right(modifiers)
                "Home" -> Key.Home(modifiers)
                "End" -> Key.End(modifiers)
                "Space" -> Key.Printable(' ', modifiers)

                else -> if (key.length == 1) {
                    Key.Printable(key[0], modifiers)
                } else {
                    null
                }
            }
        }
    }

    companion object {
        fun Terminal.read(handler: (Key) -> Boolean) {
            cursor.move { up(1) }
            cursor.hide()
            KeyReader(this).read(handler)
            cursor.show()
            cursor.move { up(3) }
        }
    }
}