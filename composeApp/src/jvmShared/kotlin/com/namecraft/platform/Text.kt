package com.namecraft.platform

import java.text.Normalizer

actual fun decomposed(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
