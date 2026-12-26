package com.namecraft.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where new versions come from, and whose signature they carry. Only tests use other values. */
@Serializable
class UpdateSource(
    val latest: String = Updates.LATEST_RELEASE,
    val latestSums: String = Updates.LATEST_SUMS,
    val downloads: String = Updates.DOWNLOADS,
    /** An RSA key as X.509 in Base64. */
    val publicKey: String = RELEASE_KEY,
    /** Lets a test on a real system go through without a click. */
    val installAtStart: Boolean = false,
) {
    companion object {
        fun read(json: String) = Json { ignoreUnknownKeys = true }.decodeFromString<UpdateSource>(json)
    }
}

/**
 * The public half of the key that signs the Android app and the list of checksums of each release.
 * The private half is only known to the release workflow.
 */
private const val RELEASE_KEY =
    "MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAuxFV5/Vglm/6B+57PTWQzo99p2oY7Oeo5iyLXBM2qBE9nmnrM4LGYve7" +
    "Ijra6kdV+jyYznNpGXXdqzvPofBh1W0SDDSay/GunYSg2iXdLAkMB7GgXhXRI2p6qhE2p28n01saPJCYa4vMwRhGn+s7o5scoHbZ" +
    "xS3AvQeXMifmVRLn2cdiBDJjS2apmawZrE+sXkOaZmz1rjDQ4lI3uqf6WgEqwR7ww8YRR/WLCSfq/2DWQDX7KzlBRIsjvPyxdx4s" +
    "NuSYRdXwZRB5+enarUEtpXXIK7KUNnTQrEJev4022vnsvMgBhPJ8WLQBuTLqOW2Fg0e9QQUfY95HsLRtqLXcZxs0dCJOlJst0yzg" +
    "7YTY9zYUDF8Bpla/0I1qqNcLAeweFaUcjTN/kc1ssAvRVJh1iI4cN7pGgH+qFMoSC2P0IHo6IY1uD9zgXAsipGtvfzn3LsdV6AAy" +
    "/RDs5nrnvaYqYk9FaY2bAfSPbPjWvHHMKEC9jQaP9u0Dc0Os8JoWAeFJbYPyKNkhKdXUDlNZxAlPHf4UX1V52OnGCAa70yyqDGtP" +
    "zbCTNzQnTUii6RsbHBMjmAXXb4ptg0Qh3H8tGRqa0cXqhcWl1ouo1AMsc0AUKfE6ru1tJy4WAP27ZFoarDLSGoWW/oGxfu3LAhjI" +
    "+PZe9S2DuA+zTOABbq5zA/RDiw0CAwEAAQ=="
