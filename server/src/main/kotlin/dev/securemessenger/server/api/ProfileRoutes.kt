package dev.securemessenger.server.api

import dev.securemessenger.server.SessionPrincipal
import dev.securemessenger.server.profile.ProfileService
import dev.securemessenger.shared.ChangePasswordRequest
import dev.securemessenger.shared.ErrorResponse
import dev.securemessenger.shared.UpdateProfileRequest
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json

fun Route.profileRoutes(service: ProfileService) {
    get("/v1/profile") {
        call.respond(service.profile(call.principal<SessionPrincipal>()!!.session))
    }
    put("/v1/profile") {
        val principal = call.principal<SessionPrincipal>()!!
        call.respond(service.update(principal.session, call.receiveLimited<UpdateProfileRequest>(Json)))
    }
    put("/v1/profile/avatar") {
        val principal = call.principal<SessionPrincipal>()!!
        val channel = call.receiveChannel()
        val bytes = channel.readRemaining(MAX_AVATAR_INPUT + 1L).readByteArray()
        if (bytes.size > MAX_AVATAR_INPUT) {
            channel.cancel(CancellationException("Payload too large"))
            throw PayloadTooLargeException()
        }
        call.respond(service.updateAvatar(principal.session, bytes))
    }
    delete("/v1/profile/avatar") {
        call.respond(service.deleteAvatar(call.principal<SessionPrincipal>()!!.session))
    }
    get("/v1/users/by-username/{username}/avatar") {
        val avatar = service.avatar(call.parameters["username"].orEmpty())
        if (avatar == null) {
            call.respond(HttpStatusCode.NotFound, ErrorResponse("AVATAR_NOT_FOUND"))
        } else {
            call.response.header(HttpHeaders.CacheControl, "private, max-age=3600")
            call.respondBytes(avatar, ContentType.Image.JPEG)
        }
    }
    post("/v1/profile/password") {
        val principal = call.principal<SessionPrincipal>()!!
        service.changePassword(principal.session, call.receiveLimited<ChangePasswordRequest>(Json))
        call.respond(HttpStatusCode.NoContent)
    }
}

private const val MAX_AVATAR_INPUT = 5 * 1024 * 1024
