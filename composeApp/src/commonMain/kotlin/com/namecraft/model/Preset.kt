package com.namecraft.model

import kotlinx.serialization.Serializable

@Serializable
data class RulePreset(
    val id: String,
    val name: String,
    val rules: List<RenameRule>,
)

@Serializable
data class PresetBundle(
    val version: Int = 1,
    val presets: List<RulePreset>,
)

@Serializable
data class AppSettings(
    val themeMode: String = ThemeMode.SYSTEM.name,
    val language: String = AppLanguage.SYSTEM.name,
    val includeSubfolders: Boolean = false,
    val includeHidden: Boolean = false,
    val changedOnly: Boolean = false,
)
