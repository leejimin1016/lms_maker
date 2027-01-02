package com.together.lmsalert

import java.net.URI

internal fun assignmentLink(school: String, raw: String?): String? {
    val path = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching {
        val base = URI(school)
        val target = base.resolve(path)
        require(base.scheme.equals("https", true) && target.scheme.equals("https", true))
        require(base.host != null && base.host.equals(target.host, true))
        require(target.rawUserInfo == null && target.port == base.port)
        require(!path.startsWith("#") && !path.startsWith("?"))
        target.toASCIIString()
    }.getOrNull()
}
