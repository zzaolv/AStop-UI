package com.zeaolv.astop.screenshots

import org.robolectric.annotation.Config

/** 简体中文（默认语言）。 */
@Config(sdk = [36], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
class ScreenshotsZhCn : ScreenshotSuite("zh-CN")

/** 英文。 */
@Config(sdk = [36], qualifiers = "en-w411dp-h891dp-xxhdpi")
class ScreenshotsEn : ScreenshotSuite("en")
