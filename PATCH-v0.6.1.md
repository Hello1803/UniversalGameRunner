# v0.6.1 — Kotlin QR build correction

- Use the documented ZXing barcode-format collection, listOf("QR_CODE"), rather than the unavailable QR_CODE_TYPES constant.
- Configure IntentIntegrator with explicit individual calls inside runCatching<Unit> to prevent cascading Kotlin type inference failures.
- Use FrameLayout.LayoutParams for ScrollView children.
- The SDK, LAN transport, room screen design, and bundled games remain unchanged.
- Compilation on the user's Android SDK is still required. This workspace has no Gradle/Android SDK installation.

Install in place using the same signing key; versionCode 8.
