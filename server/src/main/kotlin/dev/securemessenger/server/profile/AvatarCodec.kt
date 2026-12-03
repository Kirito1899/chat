package dev.securemessenger.server.profile

import dev.securemessenger.shared.ValidationException
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

class AvatarCodec {
    fun normalize(bytes: ByteArray): ByteArray {
        if (bytes.isEmpty() || bytes.size > MAX_INPUT_BYTES) throw ValidationException("INVALID_AVATAR")
        val source = ByteArrayInputStream(bytes).use { stream ->
            ImageIO.createImageInputStream(stream).use { input ->
                val readers = ImageIO.getImageReaders(input)
                if (!readers.hasNext()) throw ValidationException("INVALID_AVATAR")
                val reader = readers.next()
                try {
                    reader.input = input
                    val width = reader.getWidth(0)
                    val height = reader.getHeight(0)
                    if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION ||
                        width.toLong() * height.toLong() > MAX_PIXELS
                    ) {
                        throw ValidationException("INVALID_AVATAR")
                    }
                    reader.read(0)
                } catch (error: ValidationException) {
                    throw error
                } catch (_: Exception) {
                    throw ValidationException("INVALID_AVATAR")
                } finally {
                    reader.dispose()
                }
            }
        }
        val side = minOf(source.width, source.height)
        val x = (source.width - side) / 2
        val y = (source.height - side) / 2
        val normalized = BufferedImage(AVATAR_SIZE, AVATAR_SIZE, BufferedImage.TYPE_INT_RGB)
        val graphics = normalized.createGraphics()
        try {
            graphics.color = Color.WHITE
            graphics.fillRect(0, 0, AVATAR_SIZE, AVATAR_SIZE)
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            graphics.drawImage(source, 0, 0, AVATAR_SIZE, AVATAR_SIZE, x, y, x + side, y + side, null)
        } finally {
            graphics.dispose()
        }
        val output = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        ImageIO.createImageOutputStream(output).use { stream ->
            writer.output = stream
            val params = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = 0.88f
            }
            writer.write(null, IIOImage(normalized, null, null), params)
            writer.dispose()
        }
        return output.toByteArray()
    }

    private companion object {
        const val MAX_INPUT_BYTES = 5 * 1024 * 1024
        const val MAX_DIMENSION = 4096
        const val MAX_PIXELS = 16_000_000L
        const val AVATAR_SIZE = 512
    }
}
