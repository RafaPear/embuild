package io.github.rafap.embuild.cli.ui

import com.github.ajalt.mordant.animation.animation
import com.github.ajalt.mordant.rendering.TextStyles.dim
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.widgets.Text
import java.lang.Thread.sleep
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.random.Random

class Loading<T>(
    terminal: Terminal,
    private val message: String,
    private val action: () -> T,
) : UiElement<T>(terminal) {

    override fun renderInteractive(): T? {
        val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "embuild-loading").apply {
                isDaemon = true
            }
        }

        val future = executor.submit<T> {
            sleep(
                Random.nextLong(
                    0,
                    500
                )
            ) // Small delay to allow the user to see the loading animation before printing the success message
            action()
        }

        val frames = listOf("⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏")
        val animation = terminal.animation<Int> { frame ->
            Text("${frames[frame % frames.size]} ${dim(message)}")
        }

        var frame = 0
        var animationStarted = false
        var interrupted = false


        try {
            animationStarted = true
            animation.update(frame)

            while (true) {
                try {
                    return future.get(80, TimeUnit.MILLISECONDS)
                } catch (_: TimeoutException) {
                    frame = (frame + 1) % frames.size
                    animation.update(frame)
                }
            }
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        } catch (e: InterruptedException) {
            future.cancel(true)
            Thread.currentThread().interrupt()
            interrupted = true
            throw e
        } finally {
            if (animationStarted) {
                animation.clear()
            }
            executor.shutdownNow()
            try {
                if (!executor.awaitTermination(1, TimeUnit.SECONDS)) {
                    future.cancel(true)
                }
            } catch (_: InterruptedException) {
                interrupted = true
                future.cancel(true)
                Thread.currentThread().interrupt()
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt()
                }
            }
        }
    }

    override fun renderNonInteractive(): T? = action()

    companion object {
        fun <T> Terminal.loading(
            message: String,
            action: () -> T,
        ): T =
            Loading(this, message, action).show()
                ?: error("Loading operation returned null.")
    }
}