package com.together.lmsalert.lms.api

import kotlinx.coroutines.CancellationException

class LmsAuthException(message: String) : Exception(message)

// Optional sections may fail independently. Expiration and cancellation affect the whole request.
internal inline fun <T> optionalSection(fetch: () -> T): T? = try {
    fetch()
} catch (e: CancellationException) {
    throw e
} catch (e: LmsAuthException) {
    throw e
} catch (_: Exception) {
    null
}
