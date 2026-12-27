# Dict·Anki

Security checks run in GitHub Actions on pull requests and pushes to `main`,
with separate Foxguard, Gitleaks, and zizmor jobs. Findings fail the checks;
Gitleaks scans the full Git history and current files. Run the same checks locally
with `bash scripts/security-check.sh` with
[Foxguard](https://github.com/0sec-labs/foxguard),
[Gitleaks](https://github.com/gitleaks/gitleaks), and
[zizmor](https://docs.zizmor.sh/installation/) on PATH. Verified with versions
0.12.0, 8.30.0, and 1.32.0 respectively. The script scans source, Git history,
and current files; zizmor runs offline when GitHub Actions definitions exist.
Foxguard 0.12.0 cannot parse `DictAnkiApp.kt`, `FlashcardImageControls.kt`, or
`Theme.kt`; its clean result does not cover those files. Reviewed false positives
have individual rule suppressions and explanations beside the relevant code.

Native Android prototype for the “I just heard this” workflow:

1. Choose Spanish → English or English → Spanish lookup and enter a word or phrase.
2. Optionally paste the surrounding sentence to disambiguate it.
3. Read the local dictionary definition immediately; expand the full entry when needed. Each entry has its own collapse control, so you can keep another dictionary visible. Dictionary names remain visible while collapsed, and expanded definitions can be selected and copied.
4. Generate an editable study-card draft, generated through OpenRouter using your own API key.
5. Review the card and add a custom Recognition + Vocabulary Production note type to AnkiDroid.

The interaction is intentionally manual rather than reader-driven. It borrows Readest’s useful study-card shape: dictionary-backed content, an AI-assisted single-pass draft, explicit card choices, and a review/edit step before the note is written.

## Run

Open the repository in Android Studio and run the `app` configuration on an Android 8+ device or emulator. The checked-in workspace does not include a Gradle wrapper, so Android Studio’s bundled Gradle tooling is the expected runner for this prototype.

For a command-line build and install over ADB, run:

```sh
./scripts/build-install.sh
```

The script uses `~/Android/Sdk` by default, or `ANDROID_SDK_ROOT` if set. If Gradle is not already available, it downloads Gradle 8.9 into the ignored `.gradle/gradle-dist` directory. With more than one ADB device connected, set `ANDROID_SERIAL` to the target device serial.

Run the Compose end-to-end dictionary import and Settings tests on an emulator with:

```sh
./scripts/e2e-emulator.sh
```

The runner uses the first connected emulator, or starts the first available AVD. If no AVD exists, it creates `dict2anki-e2e` from the Android 35 Google APIs x86_64 system image. Set `ANDROID_AVD_NAME` to choose a profile or `ANDROID_SERIAL` to select an already-running emulator.

Instrumentation tests use a separate `e2e` build (`com.tim.d2a.e2e`, labeled **Dict·Anki Tests**). Test installation, data resets, and cleanup leave the regular `com.tim.d2a` app and its saved data alone. To run these tests on a connected phone, use `ANDROID_SERIAL=<phone-serial> .gradle/gradle-dist/gradle-8.9/bin/gradle :app:connectedE2eAndroidTest`, or select the `e2e` build variant in Android Studio. The former `connectedDebugAndroidTest` task is replaced by `connectedE2eAndroidTest`; `build-install.sh` still installs the regular debug app.

Lookup uses a small demo dictionary until you import your own. Connect AI in Settings when you want to generate cards. Settings lets you add multiple `.mdx` files through the Storage Access Framework. Imported dictionaries are searched together and their definitions are included as context when drafting a card. The current MDX boundary parses common MDX 1.2/2.0 raw and zlib key/record blocks and honors the encoding declared in each file. Import copies the source and decoded records to temporary files, bounds individual decompression blocks, and streams entries into SQLite to avoid holding the whole dictionary in memory. Source files up to 512 MB are accepted. Parsed entries are stored in a local SQLite index, so later launches use the searchable copy instead of reopening and decoding the original dictionary. Encrypted or LZO-compressed bundles report an import error until an additional native codec phase supports them.

Both lookup directions generate Spanish → English recognition and English-cued Spanish production cards. English lookups use headwords from your imported dictionaries (import an English–Spanish MDX for bilingual dictionary results). Generation also works without a dictionary match. AI creates five short Spanish contexts for recognition and five different contexts for production, using the same lexical expression and sense throughout. Verb examples may use different conjugations; each marked occurrence supplies that example’s Spanish answer. Supplied context is preserved as the first recognition example. Each example has its own translation. Review uses the actual Anki HTML/CSS with direction selection, a flip control, and a next-example control. All generated examples can be edited; the saved Anki fields can also be inspected. AI generation chooses the Spanish equivalent and translates any English context into Spanish for the recognition front. AI must be connected for card generation; local lookup and draft review work offline. Production is enabled by default and can be turned off.

Backing out of Review preserves an unfinished draft. Use **Continue draft** on Lookup to reopen it, and return to AnkiDroid to manage completed cards. The production switch and Add button stay together below the scrolling form; save results and validation errors remain visible there. Successful saves disable Add for unchanged content and remove the completed card from draft recovery. Editing a saved card creates a new note, with a separate context-selection key. Failed saves can be retried. Draft recovery and successful-save tracking persist across app restarts.

## OpenRouter

Card requests explicitly use `service_tier: "default"` (standard), overriding workspace tier defaults. Picker rates are **catalog minimums**, which may include Flex and therefore do not quote the standard request price. Selecting a model loads its available standard endpoints and shows their input/output price range per million tokens, excluding endpoints without structured-schema support. For example, on 2026-12-08 Gemini 3.8 Flash lists $1.875/M output for Flex and $3.75/M for standard; prices are fetched rather than hardcoded. Provider routing, account restrictions, context tiers, caching, and billable reasoning can affect the final charge. Missing prices are unavailable, never assumed free. Only the selected model loads endpoint pricing, avoiding a request for every catalog entry.

Model discovery filters `structured_outputs`; generation sends a strict `json_schema` and `provider.require_parameters: true`. The shared transport handles errors both at the top level and inside completion choices, even on HTTP 200. Request serialization runs off the main thread; cancellation cancels the OkHttp call, and in-process cooldowns use Android's monotonic clock so wall-clock changes cannot shorten or extend them.

References: [OpenRouter service tiers](https://openrouter.ai/docs/guides/features/service-tiers), [structured outputs](https://openrouter.ai/docs/guides/features/structured-outputs), [error handling](https://openrouter.ai/docs/api/reference/errors-and-debugging), and [Android coroutine best practices](https://developer.android.com/kotlin/coroutines/coroutines-best-practices).

Add an OpenRouter key in Settings and validate it with OpenRouter before use. The searchable model picker lists models that support structured output and shows input/output cost per million tokens plus a relative speed tier based on OpenRouter’s recent throughput ordering. Card generation requests a strict JSON Schema response with required fields and no extra properties, including four alternative sentence/translation pairs for each direction. The key is stored with AndroidX Security’s encrypted preferences when available; both encrypted and fallback settings preferences are excluded from cloud backup and device transfer, and the app calls the OpenAI-compatible `/chat/completions` endpoint directly from the device. The app requires a configured key and a selected model to queue phrases; sending them requires a validated connection. Saved keys are validated again on launch. If generation fails, the app shows an error and lets you retry; it never creates a dictionary-only draft.

## Flashcard images

Lookup → **Options → Generate images automatically** is on by default and remembers your choice. After you choose an image model in Review → **Memory image**, new cards generate an illustration using that model and the same OpenRouter key (a separate paid request). If no model is selected or image generation fails, the text draft remains available. Review → **Memory image** also lets you add an illustration manually. Choose an image model once, then tap **Generate image** on subsequent drafts. The app remembers the image model and sort order across launches. **Customize** accepts optional visual direction; the initial card-generation call also designs a concrete visual scene for the chosen sense, with one distinctive memory hook. Image generation combines this brief with the current Spanish expression, meaning, and context to request a striking illustration without text that works across the rotating examples. Older drafts use the same visual guidance without a saved scene brief. Regenerate keeps the previous image until a replacement succeeds; Remove excludes it from the note.

The searchable picker discovers models through OpenRouter’s `/images/models` API and loads provider pricing. It displays per-image, per-megapixel, and token-based rates in USD. **Lowest cost** compares one image at 1 MP or 300 input plus 1,500 output tokens, using the lowest listed tier; this is a comparison estimate, not a final quote. Unknown prices sort last. The chosen provider is pinned when OpenRouter supplies a provider tag. Generation uses `/images`; reported usage cost is shown after success when available. Every Generate or Regenerate is a separate paid request.

Images persist with drafts as local PNG files. Adding a note imports the image into AnkiDroid media and includes it in the existing Explanation field, keeping the v2 note schema compatible. The image appears on the answer side in both directions, including the app preview. Anki sync can then transfer the media along with the note. Custom templates must render Explanation to show the image. SVG-only outputs are unsupported; choose a raster image model.

## AnkiDroid

Install AnkiDroid and grant the database permission from Settings. The app uses the documented `content://com.ichi2.anki.flashcards` provider directly, creates or reuses the regular note type `Dict·Anki Language v2`, inserts the note, and moves every generated card into your selected deck. Choose a destination in Settings or on the review screen; the app remembers the deck across launches. Refresh the deck list after making changes in AnkiDroid. If the selected deck disappears, choose another before adding cards.

A follow-up can add model version migration, duplicate checks, and richer MDX block decompression without changing the UI flow.

Recognition shows a highlighted Spanish expression within a Spanish sentence; flipping replaces that expression with its English gloss in the same position. Production uses a different Spanish sentence, replacing the expression with a brief bracketed English gloss on the front and restoring the Spanish answer on the back. The inline slot reserves the space needed for both faces to avoid moving the surrounding words. A small EN/ES cue identifies the requested answer language. Translation, explanation, dictionary notes, and source stay under one ＋ control on the back.

Each direction draws from its own five saved contexts. Template JavaScript chooses a context on the question, avoids immediately repeating the previous context, and stores that selection under a unique note key and direction so the answer uses the same example and translation. Reviews are offline: no AI request is made when drawing a card. The first example remains usable without JavaScript or browser storage. Randomization is a presentation feature; each direction still has one Anki card and one scheduling history for all its examples.

The v2 schema stores content separately from presentation: full sentences, selected occurrence segments, expression, gloss, translations, explanation, dictionary notes, English production cue, and context collections. Editors use `[[double brackets]]` to identify one occurrence; saved sentences contain no highlighting markup. This makes later layouts possible without regenerating the data. Disabled production uses an empty `EnableProduction` field so Anki skips its card.

New note types receive the app templates once. Adding another note preserves manual changes to template names, HTML, and CSS. Settings → AnkiDroid → **Update card layout** explicitly applies the current app templates to all v2 notes, replacing manual template edits while retaining their content and review progress. Layout changes keep the same schema and note type. Schema changes require a migration: AnkiDroid’s provider cannot change field names on an existing note type. Existing v1 notes retain their fields, templates, and scheduling; this release starts new notes in v2 rather than rewriting them.

## Capture and recovery

Android **Share → Dict·Anki · Context** puts shared text in context, including short sentences without final punctuation. Tap a word in the context chip bar to use it as the target phrase (tap adjacent words to extend or trim a multi-word phrase), or highlight text in the context field and tap **Use selected phrase**, then generate the card. The shared context stays open after queueing so you can tap another word from the same sentence. Selected text **Process Text → Dict·Anki** generates immediately for short selections; **Dict·Anki · Context** (or longer text) opens as context for phrase selection. Repeated shares update the open activity.

Local lookup and draft review work without an AI connection. Drafts, archived drafts, and successful-save tracking survive rotation and app restarts. Generating another card archives the previous unfinished draft; **Other drafts** reopens it. Completed cards are removed from draft recovery and the archive, including older saved cards on startup. Editing the API key preserves drafts. Submit each phrase with **Generate meaning & card**. The form clears immediately for the next phrase; requests run in order with the context, direction, and model settings captured at submission. Queue status shows the active phrase and waiting count. Completion keeps the selected word and its text visible. **Your words** lists words as selectable cards with status badges directly on the main screen. **Needs attention** shows queued and unfinished work; **Added to Anki** shows completed words. Selecting a word changes the reading view. The highlighted study card separates the meaning, original context, and translation; dictionary references appear in their own panel. **Add to Anki** saves the displayed card and advances to the next unfinished word, or clears the reading view when none remain. Saving from card review opens the next draft, or returns to Lookup when review is finished. **Add when ready** schedules the current phrase for Anki and advances immediately. Use **Enter another word** to clear the input and reading view while keeping unfinished work saved, or **More examples · Edit card** to review and edit a finished draft. A failed request does not stop later requests. **Cancel all pending generations** cancels the active request and discards waiting requests, preserving completed drafts. A phrase is acknowledged only after its request is committed to device storage; its context, lookup direction, selected dictionary entry, text/image models, and image preference travel with it. API keys are never copied into queue records. Waiting and failed phrases survive process death, force-stop, and app restarts. Reopen Lookup and use **Resume waiting phrases**, or **Manage saved phrases** to edit, discard, or retry individual items. Resuming uses the currently validated API key and the request’s original model settings.

An in-flight request has an uncertain outcome if the process dies: it is marked **Interrupted**, retained with its original phrase/context, and never retried automatically. Retry explicitly starts a new paid request, so check drafts first. Text and draft history are committed together with the queue checkpoint before optional image generation. If image work is interrupted, the saved text draft remains reviewable and the app does not repeat text or image requests; add or retry the image from Review. Completed requests are removed from the saved queue. Cancel All removes active/waiting requests and preserves committed drafts; an Android shutdown preserves waiting requests for later resumption. Disk errors leave the phrase in the input field or saved queue instead of acknowledging work that was not stored. After a queue write fails, generation is blocked until the app process restarts so Android’s unsaved preference cache cannot be mistaken for a durable receipt; free storage and restart the app before resuming.

Immediate generation runs in a user-started `dataSync` foreground service independently of the screen; deferred work runs through WorkManager, so switching apps, locking the device, and activity recreation do not cancel it. A quiet ongoing notification offers Cancel; a separate completion notification opens Review. Android 13+ asks for notification permission on the first generation; denying it still permits generation, but hides notification drawer alerts. Text drafts are committed before optional image generation and the final draft is committed before the completion alert. Requests time out after ten minutes. Saved waiting requests can be resumed after process death or force-stop; interrupted paid requests require an explicit retry. Reopening the app restores saved drafts ahead of stale Activity snapshots, so newer background results are not overwritten.

This follows Android’s [foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types) and [notification permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission) guidance.

Set each imported dictionary to Spanish → English, English → Spanish, or both in Settings. Exact lookup preserves accents; accent-folded matches are offered as related headwords when exact and prefix results are absent. Lookup also normalizes whitespace and surrounding sentence punctuation. For Spanish inflections without a direct match, lookup offers dictionary entries for common irregular forms and plausible regular infinitives as related headwords. These are suggestions, not automatic corrections. Inflected words can also be generated directly from their context.

Anki saves first write a pending receipt, then retain the provider's note ID before moving or validating cards. An interrupted insertion with an unknown result asks you to check AnkiDroid before creating another note. Retrying a partial save resumes that note rather than inserting another. Editing a draft starts a new save identity. Model removal requires choosing a replacement explicitly; the app does not silently select another paid model.

Run the durable queue, recovery UI, and service tests with:

```sh
ANDROID_HOME="$HOME/Android/Sdk" .gradle/gradle-dist/gradle-8.9/bin/gradle :app:connectedE2eAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.tim.d2a.GenerationQueueRecoveryTest,com.tim.d2a.GenerationRecoveryE2ETest,com.tim.d2a.CardGenerationServiceTest
```

For an actual process-stop/relaunch check, run `bash scripts/test-generation-process-death.sh` with a connected device (set `ANDROID_SERIAL` if needed). It installs only the isolated test app, commits waiting/in-flight/text-ready fixtures, force-stops that app, and launches a fresh test process to verify recovery. It makes no AI requests and leaves the regular app and its data alone. The two phase-specific tests are skipped by ordinary test runs.

## Responsiveness

Startup reads encrypted settings and recovers draft history on the I/O dispatcher. Dictionary imports, permissions, indexing, lookups, and Anki provider operations run in the background; preview HTML is assembled on the Default dispatcher. Settings and draft commits are serialized off the main thread. Lookup requests cancel previous requests and discard results if their inputs have changed. Anki availability is refreshed on resume or explicit refresh rather than during recomposition.

`ResponsivenessTest` checks that startup recovery and settings reads/writes stay off the main thread. Run it with `:app:connectedE2eAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.tim.d2a.ResponsivenessTest` on a connected device.

Generation feedback stays immediately below **Generate study card**, including input validation,
queue persistence, service startup, and provider errors. Status changes are announced to accessibility
services. The phrase and context displayed in the form come from the same state used for submission;
the text field retains only selection/IME metadata locally. Submission guards always explain why a
request cannot start. `GenerationFeedbackTest` exercises text replacement, selection-only updates,
provider failure feedback, and overlong-input feedback using the isolated test app.

A restored Review route without a draft resolves to the normal Lookup route. There is only one
Lookup form and one set of submission callbacks; route recovery must never construct a usable-looking
form with placeholder actions. This prevents the former missing-draft fallback from silently
ignoring Generate taps.

On the card review screen, **Reject word** discards the unfinished word and both card directions, then opens the next draft or returns to Lookup. Rejected drafts stay discarded after restart. You can generate the corrected word later.


Lookup searches the local dictionary automatically as the phrase or context changes, and shows a
short definition beneath the input. Full dictionary entries expand on demand and contain no card-generation actions.
MDX aliases are resolved within their source dictionary, with cycles and missing targets excluded;
raw `@@@LINK=` records are never shown as definitions or supplied as AI references. Submitting a phrase keeps bulk entry available. Each queued
phrase offers **Add when ready**, **Review later** (the default), and **Reject**. Add when ready
captures the selected Anki deck and waits for text and optional image generation; setup or image
failures leave the text draft available for review. Review later clears that automatic-add choice.
These choices persist with waiting requests. Text meanings, translations, and contexts appear in
the queue as soon as the text checkpoint is saved, while the image is still generating. Reject
cancels that phrase's generation and removes its unfinished draft, allowing later phrases to continue.
Interrupted paid requests still require explicit recovery; they are never automatically repeated.

The selected word's reading view persists independently of queue membership. Its LLM meaning,
context, and translation remain visible when images finish or Anki saves complete, and other words
finishing do not change the selection. Images stay collapsed behind **View image**. Lookup options
and queue management open separately, and generation/decision controls stay below the scrolling
reading area. Dictionary references support a single LLM generation flow for the entered phrase.

Queue connectivity and retries: phrases can be saved while OpenRouter is unreachable or key validation is pending, provided an API key and text model are configured. Deferred phrases use unique, network-constrained WorkManager jobs instead of a polling loop or an idle foreground service. They wait indefinitely for connectivity, including across app exits and device restarts; Android controls execution timing and may delay background work under Doze or battery restrictions. Force-stop suspends background execution until the app is opened again. New queue records are reconciled on launch; older waiting records can be resumed explicitly.

Connectivity checks and network transport failures do not spend the two automatic generation retries. The generation failure count is committed with each phrase and survives restarts. Deferred work backs off exponentially starting at 30 seconds, with WorkManager's maximum backoff of five hours; OpenRouter's `Retry-After` header can impose an additional minimum wait. Connection probes share a persisted cooldown across phrases, preventing a batch of offline phrases from probing the same unavailable service independently. Only validated generation failures use the retry budget. Invalid credentials, insufficient credit (except an explicit temporary in-flight budget limit), and invalid requests need attention instead of retrying indefinitely. **Retry all failed** resets the budget for failed phrases; uncertain interrupted requests still require an individual explicit retry. Saved text, image generation, and Anki writes are outside the automatic text retry boundary. Automatic retries may incur another charge. A process death or Android stopping an in-flight paid request still marks it interrupted rather than repeating an uncertain outcome.

All OpenRouter traffic (key validation, text and image model/pricing discovery, card generation, and image generation) uses one cancellable OkHttp transport with shared connections and at most four concurrent requests. Socket and total-call timeouts bound requests; hidden connection retries and redirects are disabled. The transport checks Android's validated internet state before sending and shares server cooldowns, including `Retry-After`, across endpoints. Screen-scoped read requests wait for network callbacks while offline, use bounded exponential retries for transient errors, and stop with the screen's coroutine. Text model catalogs cache for ten minutes. Image catalogs share a cache across workers (ten minutes for complete pricing, one minute for incomplete pricing), avoiding repeated pricing discovery bursts.

Automatic and manual image requests now use the same durable, network-constrained queue and two-retry policy as text. Image phases retain their own retry count, saved prompt and selected image model; connectivity failures don't consume retries. A text checkpoint is saved before the queue switches to its image phase, so resuming an image never regenerates the text. Manual Regenerate preserves the previous image until a replacement succeeds. Interrupted paid image requests require explicit retry. Catalog/key reads do not create background jobs after their screen is closed.
