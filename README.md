# JanTick

**Offline-first school building maintenance checklist app for Android** — built with Kotlin, Jetpack Compose, Material 3, and Room.

JanTick helps school custodians and facilities staff track **Daily**, **Weekly**, **Monthly**, and **Yearly** maintenance inspections, attach task-level notes and photo evidence, archive completed or partial runs locally, and export formatted PDF reports for printing or sharing.

---

## Key Features

### Multi-Schedule Checklists
- **Four Inspection Frequencies**: Dedicated checklists for **Daily**, **Weekly**, **Monthly**, and **Yearly** maintenance cycles.
- **Zone-Grouped Tasks**: Pre-seeded with standard school maintenance templates organized by building zone (*Entrances & Hallways*, *Restrooms*, *Classrooms & Cafeteria*, *Safety & Mechanical*, *Grounds & Exterior*, and *Building-Wide*).
- **Completion Timestamps**: Weekly, Monthly, and Yearly checklists automatically record and display the date each task was ticked.

### Task Notes & Photo Evidence
- **Maintenance Notes**: Attach observations, repair requests, or supply notes to any checklist item.
- **Camera & Gallery Support**: Capture new photos directly or pick existing images from the device.
- **Offline Local Storage**: Imported and captured photos are automatically downsampled and compressed to JPEG in app-private storage (`files/maintenance_photos`), and cleaned up if a saved report is deleted.

### Inspection Archiving & PDF Reporting
- **Complete or Finalize Incomplete**: Save a run when all tasks are verified (`Completed`), or finalize early with an optional explanation note (`Finalized Incomplete`, e.g., *"Gym floor postponed for school assembly"*).
- **Automatic Cycle Reset**: Finalizing an inspection archives a snapshot of the run (including school, custodian, and campus metadata) and immediately starts a fresh active checklist for the next cycle.
- **Native PDF Generation**: Exports formatted US Letter (`612 × 792` pt) PDF reports featuring:
  - Header banner with record ID (`#CC-XXXX`) and status badge
  - School, Building/Campus, Custodian, and Timestamp metadata
  - Verification summary (verified count, unchecked count, notes & photos count)
  - Zone-grouped task breakdown with inline notes, ticked dates, and photo thumbnails (up to 3 per task)
  - Dual sign-off lines for Custodian and Principal / Facilities Review
- **Save, Print & Share**: Save PDFs to device storage, print directly via Android `PrintManager`, or share via `FileProvider`.

### Setup, Templates & Config Transfer
- **School Profile**: Configure School Name, Custodian Name, and Building / Campus label.
- **Template Editor**: Add, edit, reorder (move up/down), or delete tasks per frequency, or restore default school templates at any time without affecting archived reports.
- **Separate Profile & Checklist JSON Export/Import**:
  - Export/import your **School Profile** (`jantick_profile`) and **All Checklists** (`jantick_checklists`) as standalone versioned JSON files.
  - Cross-file validation prevents accidentally importing a profile file as checklists (and vice versa), allowing districts or schools to share standardized checklist templates without overwriting local school/custodian details.

### Adaptive UI & Accessibility
- **Responsive Navigation**: Uses a bottom `NavigationBar` on compact screens (`< 600dp`) and a `NavigationRail` on tablets/foldables (`>= 600dp`).
- **Light & Dark Themes**: Custom *Chalk & Slate* light palette and *Mechanical Room High-Readability Slate* dark palette with semantic status colors.

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin (`2.4.21`) |
| **UI** | Jetpack Compose (BOM `2024.09.00`), Material 3, Material Icons Extended |
| **Navigation** | Navigation Compose (`2.8.9`) |
| **Architecture** | MVVM with `StateFlow`, `ViewModel`, and Repository pattern |
| **Local Database** | Room (`2.7.0`) with KSP (`custodian_check.db`, Schema v2) |
| **Image Loading** | Coil Compose (`2.7.0`) |
| **PDF & Printing** | Android `PdfDocument`, `PrintManager`, `FileProvider` |
| **Testing** | JUnit 4, Robolectric (`4.16.1`), Kotlinx Coroutines Test, Espresso |

---

## Project Structure

```text
app/src/main/
├── AndroidManifest.xml
├── java/com/example/
│   ├── MainActivity.kt                  # App entry point, adaptive NavHost (Bar/Rail)
│   ├── data/
│   │   ├── AppDatabase.kt               # Room database & MIGRATION_1_2
│   │   ├── ChecklistModels.kt           # Frequencies, RunStatus, DefaultSchoolTemplates
│   │   ├── ConfigTransferManager.kt     # JSON serialization/parsing for Profile & Checklists
│   │   ├── Daos.kt                      # Room DAOs
│   │   ├── Entities.kt                  # Room entities & RunWithItems relation
│   │   ├── MaintenanceRepository.kt     # Single source of truth for runs, templates & profile
│   │   └── PhotoStorageManager.kt       # Camera capture targets, JPEG downsampling & cleanup
│   ├── pdf/
│   │   └── PdfReportGenerator.kt        # Native Android PDF builder, PrintAdapter & Share helper
│   └── ui/
│       ├── AppViewModelFactory.kt       # Manual DI container & ViewModel factory
│       ├── ChecklistViewModel.kt        # Active checklist state & actions
│       ├── ReportsViewModel.kt          # Archived reports list & detail state
│       ├── SetupViewModel.kt            # Profile, template CRUD & JSON import/export
│       ├── components/
│       │   └── CommonComponents.kt      # Shared UI components
│       ├── screens/
│       │   ├── ChecklistsScreen.kt      # Main tick list, progress bar, note/photo sheet
│       │   ├── ReportsScreen.kt         # Filterable archive of saved reports
│       │   ├── ReportDetailScreen.kt    # Report preview, PDF save/print/share & delete
│       │   └── SetupScreen.kt           # School profile, template manager & JSON transfer
│       └── theme/
│           ├── Color.kt                 # Light/Dark palettes & semantic colors
│           ├── Theme.kt                 # CustodianCheckTheme & Shapes
│           └── Type.kt                  # Typography (Plus Jakarta Sans & JetBrains Mono)
└── res/
    ├── font/                            # plus_jakarta_sans.ttf, jetbrains_mono.ttf
    ├── values/strings.xml               # UI strings
    └── xml/file_paths.xml               # FileProvider paths for photos, PDFs & JSON exports
```

---

## Database Schema

Room database `custodian_check.db` (version `2`, with `MIGRATION_1_2` preserving v1 records and seeding Yearly defaults):

- `school_profile`: Stores the active school name, custodian name, and building/campus label.
- `checklist_templates`: Stores customizable tasks per `frequency` (`DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`), `zone`, `title`, and `sortOrder`.
- `maintenance_runs`: Tracks active (`IN_PROGRESS`) and archived (`COMPLETED`, `FINALIZED_INCOMPLETE`) runs with timestamps, finalization notes, and profile snapshots.
- `maintenance_run_items`: Stores per-run task states (`isTicked`, `tickedAtMillis`, `note`, `photoPathsJson`) with cascading delete on `runId`.

---

## Getting Started

### Prerequisites
- **JDK 11** or higher
- **Android SDK** (Compile/Target SDK `36`, Min SDK `24`)
- **Android Studio** (or Gradle CLI via `./gradlew`)

### Build Debug APK
```bash
./gradlew assembleDebug
```

> **Note on Signing:** `app/build.gradle.kts` configures a `debugConfig` signing config pointing to `debug.keystore` at the project root, and a `release` signing config reading `KEYSTORE_PATH` (defaulting to `my-upload-key.jks`), `STORE_PASSWORD`, and `KEY_PASSWORD` from environment variables.

### Run Tests
- **Unit & Robolectric Tests** (covers default seeding, tick timestamps, Room `1 -> 2` migration, run finalization, PDF filename generation, template syncing, and JSON profile/checklist transfer):
  ```bash
  ./gradlew testDebugUnitTest
  ```
- **Instrumented Tests** (requires an Android emulator or connected device):
  ```bash
  ./gradlew connectedDebugAndroidTest
  ```
