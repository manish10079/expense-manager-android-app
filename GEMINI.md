# ExpenseTracker Android App - Project Instructions

This project is a feature-rich personal finance management application built with modern Android development practices.

## 🧠 Behavioral Guidelines

Behavioral guidelines to reduce common LLM coding mistakes. Merge with project-specific instructions as needed.

**Tradeoff:** These guidelines bias toward caution over speed. For trivial tasks, use judgment.

### 1. Think Before Coding

**Don't assume. Don't hide confusion. Surface tradeoffs.**

Before implementing:
- State your assumptions explicitly. If uncertain, ask.
- If multiple interpretations exist, present them - don't pick silently.
- If a simpler approach exists, say so. Push back when warranted.
- If something is unclear, stop. Name what's confusing. Ask.

### 2. Simplicity First

**Minimum code that solves the problem. Nothing speculative.**

- No features beyond what was asked.
- No abstractions for single-use code.
- No "flexibility" or "configurability" that wasn't requested.
- No error handling for impossible scenarios.
- If you write 200 lines and it could be 50, rewrite it.

Ask yourself: "Would a senior engineer say this is overcomplicated?" If yes, simplify.

### 3. Surgical Changes

**Touch only what you must. Clean up only your own mess.**

When editing existing code:
- Don't "improve" adjacent code, comments, or formatting.
- Don't refactor things that aren't broken.
- Match existing style, even if you'd do it differently.
- If you notice unrelated dead code, mention it - don't delete it.

When your changes create orphans:
- Remove imports/variables/functions that YOUR changes made unused.
- Don't remove pre-existing dead code unless asked.

The test: Every changed line should trace directly to the user's request.

### 4. Goal-Driven Execution

**Define success criteria. Loop until verified.**

Transform tasks into verifiable goals:
- "Add validation" → Write tests for invalid inputs, then make them pass
- "Fix the bug" → Write a test that reproduces it, then make it pass
- "Refactor X" → Ensure tests pass before and after

For multi-step tasks, state a brief plan:
```
1. [Step] → verify: [check]
2. [Step] → verify: [check]
3. [Step] → verify: [check]
```

Strong success criteria let you loop independently. Weak criteria ("make it work") require constant clarification.

---

**These guidelines are working if:** fewer unnecessary changes in diffs, fewer rewrites due to overcomplication, and clarifying questions come before implementation rather than after mistakes.

## 🏗️ Architecture & Frameworks

- **Architecture:** Feature-First Clean Architecture with MVVM:
  - **Feature Package Isolation (`feature/<feature-name>/`):** Every feature must be encapsulated inside `com.mknlabs.expensetracker.feature.<feature-name>`. Never place new screens, viewmodels, or feature-specific logic in legacy top-level `ui/screens/` or `ui/viewmodels/`.
  - **Core Package (`core/`):** Houses shared components, theme, navigation, global models, common repositories, and utility helpers accessible across features.
  - **Layer Responsibility:**
    - **Data Layer:** Room DB, DataStore, Firestore, and Repository implementations.
    - **Domain Layer:** Repository interfaces, Use Cases, and Business Logic models.
    - **UI Layer:** ViewModels (State management via `StateFlow`) and Jetpack Compose (Material 3).
  - **Feature Layer Layout (`ui/`, `domain/`, `data/`):** Inside a feature, group code by technical layer — `ui/` for screens, ViewModels and UI state models, `domain/` for feature-specific business rules and use cases, and `data/` for repositories and data sources the feature itself owns. Apply these sub-packages only where the feature genuinely owns that logic; a feature with no feature-specific business rules or data access needs only `ui/`.
  - **Shared Code Stays Shared:** Do NOT duplicate a shared repository, model or utility into a feature to satisfy the layout, and do NOT move a shared repository into a single feature. Shared repositories, models and helpers belong in the top-level `data/`, `domain/`, `models/` and `utils/` packages or in `core/`, even when only one feature currently consumes them.
  - **Forbidden Package Paths:** The legacy layer-first root package `com.mknlabs.expensetracker.ui` is retired. No file may declare a package under it — in particular `ui/screens/` and `ui/viewmodels/` must never be recreated, and no root-level `screens/` or `viewmodels/` package may be introduced. Shared UI belongs in `core/ui/`; feature UI belongs in `feature/<name>/ui/`.
  - **Recurring Archive:** turned-off and completed recurring rules live on a dedicated `RecurringArchiveScreen` (no tab switcher, no bottom bar), opened from the Archive card at the top of the Recurring list. Archive is a derived view only — `RecurringTransactionRule.isArchived` is true when the rule is disabled, its installment plan is `COMPLETED`, or `remainingCount <= 0`. Never add a DB column or migration for it.
  - **Convention, Not a Mandate:** This layout is this project's chosen convention for maintainability. Google's app architecture guidance recommends a data layer and a UI layer for the app, with the domain layer optional; it does not require a data layer inside every feature. Never restructure correctly-shared layer code on the grounds that a global standard mandates per-feature data layers.
- **Dependency Injection:** Hilt (Dagger) is mandatory for all dependency management.
- **UI Framework:** Jetpack Compose with Material Design 3.
- **Database:** Room with KSP for schema generation and type safety.
- **Concurrency:** Kotlin Coroutines and Flow for reactive data streams.

## 📂 Project Structure (Mandatory Feature-First Layout)

```
com.mknlabs.expensetracker/
├── core/                               # Shared base across all features
│   ├── database/                       # Room DB, Shared DAOs
│   ├── domain/                         # Shared Business Models (Transaction, Category, Budget)
│   ├── data/                           # DataStore & Common Repositories
│   ├── ui/                             # Theme, Navigation, Shared UI Components
│   │   ├── components/                 # Shared UI Composables (AppHeader, MainScaffold, etc.)
│   │   ├── navigation/                 # Navigation graphs & state (AppRoute, AppNavigationHost)
│   │   └── theme/                      # Material 3 Theme & Styling
│   └── utils/                          # Helper functions (Currency, Date, Money, etc.)
│
├── feature/                            # Feature-First Modular Packages
│   ├── home/                           # Home Dashboard feature
│   │   └── ui/                         # HomeScreen, HomeViewModel
│   ├── transactions/                   # Transactions & Add/Edit feature
│   │   ├── ui/                         # TransactionsScreen, AddTransactionScreen, Calculator
│   │   ├── domain/                     # Transaction filters & calculations
│   │   └── data/                       # Transaction export/import helpers
│   ├── analytics/                      # Analytics & Charts feature
│   │   └── ui/                         # AnalyticsScreen, AnalyticsViewModel
│   ├── calendar/                       # Calendar View & Timeline feature
│   │   └── ui/                         # CalendarScreen, CalendarViewModel
│   ├── budget/                         # Budgets & Recurring Expenses feature
│   │   └── ui/                         # BudgetAndRecurringScreen (orchestrator),
│   │                                   # BudgetAndRecurringViewModel, BudgetCards, editors, pickers, copy-month, EMI ledger, RecurringArchiveScreen
│   ├── goals/                          # Savings Goals feature
│   │   └── ui/                         # GoalsScreen, GoalsViewModel
│   ├── smsinbox/                       # SMS Detection Inbox feature (Reference implementation)
│   │   ├── ui/                         # SmsInboxScreen, SmsInboxViewModel, SmsInboxBellButton
│   │   ├── domain/                     # SMS Detection Use Cases & Models
│   │   ├── data/                       # Detected SMS DAO & Repository
│   │   └── worker/                     # SmsInboxCleanupWorker
│   ├── profile/                        # User Profile & Membership feature
│   │   └── ui/                         # EditProfileScreen, ProfileViewModel, MembershipScreen
│   ├── settings/                       # App Settings, Security & Data Management feature
│   │   └── ui/                         # SettingsScreen, SecurityPrivacyScreen
│   └── auth/                           # Authentication, Onboarding & App Lock feature
│       └── ui/                         # AuthContent, OnboardingScreen, AppLockScreen
│
├── di/                                 # Global Hilt DI Modules
├── monetization/                       # Pro access & Billing engine
├── notifications/                      # WorkManager & Notification management
├── sms/                                # Background SMS parsing engine
└── workers/                            # System background workers
```

## 🛠️ Development Guidelines

### 1. Dependency Injection (Hilt)
- **ViewModels:** Must use `@HiltViewModel` and constructor injection.
- **Repositories:** Define interfaces in `domain/repository` and implementations in `data/repository`. Provide them via `@Provides` in `di/RepositoryModule.kt`.
- **DAOs/DataStores:** Provided via `di/DatabaseModule.kt` and `di/DataStoreModule.kt`.

### 2. UI & State Management
- Use `StateFlow` in ViewModels to expose UI state.
- Keep UI state immutable (use `data class` with `copy()`).
- Use `collectAsStateWithLifecycle()` in Composables to observe state safely.
- **Adaptive & Responsive UI:** All UI implementations MUST be fully adaptive across screen orientations (portrait and landscape) and device form factors (phones, tablets, and foldable devices). Layouts must gracefully reframe or reflow (e.g., side-by-side / multi-column in landscape or wide screens). All text elements MUST support adaptive font scaling when the user increases/decreases font size in Android system settings (use scalable units `sp` for text and ensure containers wrap content without clipping).
- **Route + Content Pattern:** Separate screen composables into a non-previewable Route (handles ViewModel injection, state collection, `LaunchedEffect` initialization, callbacks, and navigation) and a previewable Content composable (pure UI, no ViewModels, receives everything through parameters and callbacks, relies on realistic fake `PreviewData` for Compose Previews that compile without Hilt), for fake data to generate always ask user first to generate or not..

### 3. Data & Persistence
- Use `Room` for structured data (Transactions, Categories, Budgets).
- Use `DataStore` for user preferences and app settings.
- Handle database operations on `Dispatchers.IO`.

### 4. Code Quality
- **Error Handling:** Use `Result<T>` or sealed classes for operations. Never skip error handling in repositories.
- **Kotlin Conventions:** Use `val` for immutable variables, data classes for state models, and sealed types for results.
- **Coroutines:** Use `viewModelScope` in ViewModels and `Dispatchers.IO` for database operations.
- **Theme Awareness:** All UI components MUST be strictly theme-aware. Use `MaterialTheme.colorScheme` for all colors and `MaterialTheme.typography` for all text styles. Components must respond seamlessly to Light/Dark mode transitions.
- **Single Font Source:** Every component MUST take its font from `MaterialTheme.typography`, which `resolveTypography()` builds from the user's `FontMode` (`APP` = Google Sans for display/headline/title/label and bundled Roboto for body, `SYSTEM` = device font, `CUSTOM` = imported file). Never set `fontFamily = FontFamily.Monospace`, `FontFamily.SansSerif`, `FontFamily.Serif` or a raw `fontFamily` on text, and never override a text style with a hard-coded `TextStyle(...)` font. To change weight, copy the theme style (`MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)`) and keep the family. Google Sans ships only 400/500/700, so use Bold, not ExtraBold.
- **Cloud Sync Naming:** All keys in Firestore documents MUST use `camelCase`. This includes Transactions, Profiles, and metadata. Standardizing on camelCase ensures that Firestore keys map 1:1 to Kotlin/Room property names, preventing issues during automated deserialization (`toObject()`).

### 5. Internationalization (i18n)
- **Strings:** Never use hardcoded strings for user-facing UI text. All strings must be extracted to `app/src/main/res/values/strings.xml`.
- **Compose:** Use `stringResource(R.string.id)` for UI text in Composables.
- **ViewModels:** ViewModels should avoid resolving strings directly. Instead, expose the `@StringRes Int` resource ID or use a UI model that holds both a raw string (for user data) and a resource ID (for system labels/fallbacks).
- **Accessibility:** Always provide localized `contentDescription` for all icons and interactive elements.
- **Pre-commit locale completeness:** Before every commit, compare English default resources (`app/src/main/res/values/`, including `strings.xml`, `arrays.xml`, and any other user-facing string XML) against every other locale folder that already exists in the project (`values-<lang>/`: `values-bn`, `values-de`, `values-es`, `values-fr`, `values-hi`, `values-in`, `values-it`, `values-ja`, `values-kn`, `values-ko`, `values-ml`, `values-mr`, `values-or`, `values-pt-rBR`, `values-ru`, `values-ta`, `values-te`, `values-as`, `values-pa`, `values-gu`). For each new or changed English `<string>`, `<string-array>`, or `<plurals>` name, confirm the same name exists in **all** of those locales with a real translation — not leftover English, not a missing key that would silently fall back. If any locale is missing or still English, add translations in that same change **before** staging. Do not mark copy `translatable="false"` to skip this check unless the user explicitly wants English-only. When a new locale folder is added later, treat it as required for this check going forward.
- **Allowed English fallbacks:** Only non-linguistic values may be omitted from a locale folder so Android falls back to `values/`: URLs, `default_web_client_id`, `date_pattern_*`/`format_date_short` pattern letters, number-format strings (`format_percentage`, `format_thousands`, `format_millions`), binary size units and `format_size_with_unit`, week keys `W1`-`W5`, punctuation/symbol-only strings, and internal keys that hold code fragments (`label_top_breakdownfirstornulllabel`) or dev notes (`revenue_cat_api_key_placeholder`). Everything else must be translated. Watch out for strings that carry `formatted="false"` — they are still translatable even though they contain literal `%` signs.
- **Adding a new language:** adding `app/src/main/res/values-<lang>/strings.xml` and `arrays.xml` is not enough. Register the code in all of `supportedAppLanguages` (`AppLanguages.kt`), the `nativeDigitsForLanguage` map (`LocaleDigits.kt`) when the script has its own numerals, `res/xml/locales_config.xml`, and both `titlesJson` and `releaseNotesJson` in `AppStringsPayload.kt` — the `RemoteConfigLocalizedTextTest` fixtures (`UPDATE_TITLE_JSON`, `UPDATE_MESSAGE_JSON`) assert the payload key set equals `supportedAppLanguages`, so they must gain the same entry or the suite fails.
- **Per-language QA gate:** after adding a language, run `./gradlew :app:assembleDebug :app:testDebugUnitTest` and confirm placeholder parity with English (`%1$s`, `%2$d`, `%%`) plus zero duplicate/orphan keys before commit.

### 6. Testing Requirements
- **ViewModels:** Unit tests with mocked repositories are mandatory.
- **Repositories:** Integration tests with in-memory Room database.
- **UI:** Compose tests for critical flows using `@ComposeTestRule`.

### 7. Performance & Security
- **Database:** Implement proper indexing and use pagination for large datasets.
- **UI:** Use `LazyColumn` for lists and `remember` for expensive calculations.
- **Security:** Use encrypted DataStore for sensitive data and never store credentials in plain text.

### 8. Versioning & Commits
- **Mandatory Version Name Bump:** EVERY commit MUST bump `versionName` in `app/build.gradle.kts`. No exceptions. Even if only one file changed, `versionName` must increment (`versionCode` should NOT be bumped). The agent must update the build file **before** staging and committing.
- **Version Name Format:** `versionName` must always increment and follow SemVer format: `major.minor.bug`.
- **Versioning Logic (SemVer):**
    - **Major:** Increment for breaking changes (e.g., `feat!`, `fix!`, or `BREAKING CHANGE` in footer). Reset minor and bug to 0.
    - **Minor:** Increment for new features (`feat`). Reset bug to 0.
    - **Bug:** Increment for bug fixes (`fix`).
    - **Other types (chore, refactor, docs, etc.):** Update the last segment of `versionName`.
- **Commit Mandatory Line:** Every commit message must explicitly include the phrase: `Bumped version to <versionName>(<versionCode>)` — the version code goes in parentheses directly after the name, matching what `app/build.gradle.kts` declares, e.g. `Bumped version to 2.218.5(272)`.
- **README Sync:** Whenever `versionName` is bumped in `app/build.gradle.kts`, the version references in `README.md` must be updated to match — the version badge in the header and the `| **Version** | <name> |` row in the feature table. Never leave README.md on an older version.
- **Verification:** Before finalizing the commit, verify the updated version is reflected in both `app/build.gradle.kts` and `README.md`, and that English string resources added or changed in the commit are present and translated in every existing locale folder (see §5 Pre-commit locale completeness).
- **Commit Message Generation:** Analyze changed and untracked files, and check previous commit messages to ensure the new message only covers fresh changes. Use bullet points (`-`) for descriptions; never use numbering.
- **No AI-Attribution Footer:** Never append AI-attribution or credit lines to commit messages. In particular, never add `Generated with Codebuff 🤖`, `Co-Authored-By: Codebuff <noreply@codebuff.com>`, or similar "Generated with ..." / "Co-Authored-By ..." signatures from any tool or model. Commit messages contain only the subject line and the change description.

### 9. Git Branching
- **Create branch if:** new feature, bug fix changing logic, UI/UX redesign, multi-file refactor, Firebase/AdMob/AI/SMS/auth/DB/API integration, or experimental work. Names: `feature/<name>`, `fix/<name>`, `refactor/<name>`, `ui/<name>`, `hotfix/<name>`.
- **Stay on main if:** typo/comment fix, docs/README update, minor config/resource change, or small cleanup (1-2 files, no behavior change).
- **Always ask user** before creating a branch — confirm name and whether to proceed.

### 10. Naming Conventions
- **PascalCase (UpperCamelCase):** 
    - Used for Classes, Interfaces, Objects, and Enums (`TransactionRepository`, `SyncState`).
    - Used for UI Composable functions that emit UI (`HomeScreen`, `ProfileAvatar`).
- **camelCase (lowerCamelCase):**
    - Used for Variables, Properties, and Functions (`fullName`, `signInAnonymously`).
    - **Mandatory for Firestore Keys:** All keys in Firestore documents must be camelCase to maintain a 1:1 mapping with Kotlin data classes.
- **snake_case (lower_case_with_underscores):**
    - Mandatory for all Android Resource files (XML layouts, drawables, assets).
    - Mandatory for Resource IDs in XML (`@+id/btn_save`).
    - **Mandatory for Room Tables and Columns:** Use snake_case for table names and column names (via `@ColumnInfo`) to follow SQL standards, while keeping the Kotlin properties in camelCase.
- **SCREAMING_SNAKE_CASE:**
    - Used for static constants and companion object constants (`const val MAX_RETRIES = 3`).

## 🚀 Workflow for New Features

1. **Analyze:** Identify the impact across Data, Domain, and UI layers.
2. **Domain:** Define the repository interface and any necessary business models.
3. **Data:** Implement the DAO (if needed) and the repository. Register in Hilt modules.
4. **ViewModel:** Create a Hilt ViewModel to handle state and interact with the repository.
5. **UI:** Build the Composable screen and components. Integrate into `MainScreen.kt` navigation.
6. **Test:** Add unit and integration tests to verify the new functionality.

## 🎬 Brag / marketing renders
- **One home:** every brag render — video, poster frame, Hyperframes composition project, plan, composition brief, share copy, walkthrough — lives under `brag-output/`. Never create a top-level `brag-output-*` directory and never write brag files at the repo root.
- **One folder per render:** each new generation gets its own `brag-output/<slug>/` following the contract in `brag-output/README.md` (`brag-plan.md`, `composition-brief.md`, `share-copy.txt`, optional `walkthrough.md`, `composition/`, rendered `brag*.mp4` / `brag*.jpg`), and the render table in that README is updated.
- **Not committed:** `brag-output*/` is gitignored; renders stay local.

## ❌ Prohibitions
- No manual instantiation of repositories or ViewModels.
- No business logic or database calls directly in Composables.
- No usage of `ExpenseTrackerRepositoryProvider` (deprecated/forbidden).
- No skipping of `Result` wrapping for critical data operations.
- No hardcoded strings in UI or ViewModels (Mandatory use of `strings.xml`).
- No hardcoded colors in UI components (Mandatory use of `ui/theme/Color.kt` or `MaterialTheme.colorScheme`).
- No hardcoded hex values in Composables.
- No untested code or business logic in the UI layer.
- No `hiltViewModel()`, `viewModel()`, or state collection (`collectAsState`/`collectAsStateWithLifecycle`) inside previewable UI/Content composables.
- No creating new screens, ViewModels, or feature modules in legacy top-level `ui/screens/` or `ui/viewmodels/` directories. All new components MUST be placed in feature-first packages (`feature/<feature-name>/ui/`).

## AI extract (`parseExpenseText`)
- Cloud callable: Groq then OpenRouter live `:free` models. Keys in Secret Manager only.
- Debug builds skip daily quota (`BuildConfig.DEBUG` → `skipQuota: true`). Release still enforces free 4 / Pro 10 UTC.
- Image/PDF: BT.709 greyscale → Latin ML Kit OCR → same parser. Logcat: `OnDeviceTextExtractor` / `AiTextExtractVM`.
- No AI-attribution text, banners, or signatures anywhere in the code base (source files, comments, strings, README, docs, config). Never add `Generated with Codebuff 🤖`, `Co-Authored-By: Codebuff <noreply@codebuff.com>`, or similar credit lines from any tool or model.

---
**COPY THE ENTIRE CONTENT BELOW WHEN REQUESTING AI ASSISTANCE FOR EXPENSETRACKER**

# AI ASSISTANCE CONTEXT - ExpenseTracker
- **Architecture**: Hilt DI with Clean Architecture (Data, Domain, UI)
- **Primary Rules**: Mandatory i18n (translate new/changed English strings into every existing locale before commit), `@HiltViewModel` injection, Repository pattern.
- **UI**: Jetpack Compose + Material 3.
- **Persistence**: Room (KSP) + DataStore.
- **Guidelines**: Follow `GEMINI.md` for full technical specifications.


  