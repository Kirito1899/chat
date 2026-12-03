package dev.securemessenger.server.api

import dev.securemessenger.server.updates.LocalUpdateStore
import dev.securemessenger.shared.ErrorResponse
import dev.securemessenger.shared.ValidationException
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import java.nio.file.Files

fun Route.updateRoutes(store: LocalUpdateStore) {
    get("/v1/updates/{variant}/manifest") {
        val variant = call.parameters["variant"].orEmpty()
        if (variant !in setOf("a", "b", "testa", "testb")) throw ValidationException("INVALID_UPDATE_VARIANT")
        val manifest = store.manifest(variant)
        if (manifest == null) {
            call.respond(HttpStatusCode.NotFound, ErrorResponse("UPDATE_NOT_FOUND"))
        } else {
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(Files.readString(manifest), ContentType.Application.Json)
        }
    }
    get("/v1/updates/{variant}/download") {
        val variant = call.parameters["variant"].orEmpty()
        if (variant !in setOf("a", "b", "testa", "testb")) throw ValidationException("INVALID_UPDATE_VARIANT")
        val apk = store.apk(variant)
        if (apk == null) {
            call.respond(HttpStatusCode.NotFound, ErrorResponse("UPDATE_NOT_FOUND"))
        } else {
            call.response.header(HttpHeaders.CacheControl, "public, max-age=3600")
            call.response.header(
                HttpHeaders.ContentDisposition,
                ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "Ami-${variant.uppercase()}.apk").toString(),
            )
            call.respondFile(apk.toFile())
        }
    }
}
