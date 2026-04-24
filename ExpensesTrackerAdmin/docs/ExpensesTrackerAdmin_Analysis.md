# ExpensesTrackerAdmin — Comprehensive Project Analysis

---

## Project Overview

**Primary Purpose:**
An admin-side expense tracking application that allows users to manage construction/project budgets with associated expenses, capture receipt photos with GPS location, handle multi-currency amounts with live USD conversion, and synchronize all local data (projects, expenses, receipt images) to a Supabase backend.

**Target User:**
An administrative user / project manager responsible for tracking and reporting project expenses — likely within a construction or departmental budget management context (based on fields like `clientDepartment`, `specialRequirements`, `projectManager`, `projectBudget`).

---

## Detailed User Flow

### App Launch Flow

```
System Splash → MainActivity
                  │
                  ▼
         BottomNavigationView (3 tabs)
         ├── Projects (start destination)
         ├── Search
         └── Sync
```

### Project Management Flow

```
ProjectList
  ├── FAB (+) → ProjectForm (create mode)
  │              Step 1: Form fields → Live validation
  │              Step 2: Confirmation screen
  │              Step 3: Save → Return to list
  │
  ├── Tap project → ProjectDetail
  │                  ├── Edit → ProjectForm (edit mode, pre-filled)
  │                  └── "Manage Expenses" → ExpenseList
  │
  └── Long-press → Delete confirmation dialog
```

### Expense Management Flow

```
ExpenseList (per-project)
  ├── Header: Total USD expense + expense count
  ├── FAB (+) → ExpenseForm (create mode)
  │              ├── Amount → Live USD conversion via CurrencyApi
  │              ├── Camera → ReceiptCamera (CameraX) → JPEG path
  │              ├── Location → LocationManager (GPS + reverse geocode)
  │              ├── Budget overrun warning (vs. remaining budget)
  │              └── Date range validated against parent project
  │
  ├── Tap expense → ExpenseForm (edit mode)
  └── Long-press → Delete confirmation dialog
```

### Search Flow

```
SearchFragment
  ├── Real-time search bar (300ms debounce via flatMapLatest)
  ├── Quick-filter status chips (Active/Completed/On Hold — single select)
  ├── "Advanced" → AdvancedSearchBottomSheet
  │     Date range + manager name + status
  └── Tap result → ProjectDetail
```

### Sync Flow

```
SyncFragment
  ├── Network status banner (green/red)
  ├── Unsynced counts: X projects, Y expenses, Z receipts
  ├── "Start Sync" button
  │     Step 1: Upsert projects → Supabase Postgrest
  │     Step 2: Upsert expenses → Supabase Postgrest
  │     Step 3: Upload receipts → Supabase Storage bucket
  │     Step 4: Mark all is_synced = true in Room
  └── Result: Success/Error card with retry
```

### Conditional / Edge Cases

| Scenario | Behavior |
|---|---|
| Offline during sync | `NetworkMonitor` → `SyncState.Error(NoNetwork)` |
| Budget exceeded | `ExpenseFormViewModel.budgetExceeded` → warning displayed, still savable |
| Currency API fails | `amountUsd` gracefully falls back to null/0 |
| End date before start date | Cross-field validation blocks confirmation |
| Duplicate project code | `ProjectDao.getProjectByCode()` uniqueness check |
| No unsynced items | Sync button disabled, counts show 0 |

---

## Core Features Breakdown

### 1. Project Management

- **Full CRUD** — code, name, description, manager, budget, status, dates, client department
- **Status tracking**: Active, Completed, On Hold
- **Sync status chip** per project (synced / not synced)
- **Offline-first**: All data persisted in Room before any sync attempt

### 2. Expense Management

- **CRUD** expenses with FK cascade delete to parent project
- **Multi-currency**: Any currency → live USD conversion via `CurrencyApi`
- **Receipt capture**: CameraX full-screen → JPEG in `filesDir/receipts/`
- **GPS auto-fill**: `FusedLocationProviderClient` + reverse geocoding
- **Budget overrun detection**: Real-time comparison against project remaining budget
- **Date range validation**: Expense date must fall within project start/end

### 3. Search & Filtering

- **Real-time debounced search** (300ms `flatMapLatest`) across project name + description
- **Quick-filter chips** for project status (single-select)
- **Advanced filter bottom sheet**: date range + manager + status, composed into `AdvancedFilters` data class

### 4. Cloud Synchronization

- **Two-step upsert**: Projects first → Expenses second (preserves FK relationships)
- **Receipt image upload** to Supabase Storage bucket
- **Progress tracking**: Sealed `SyncProgress` — `SyncingProject | SyncingExpense | UploadingReceipt | Success | Error | NoNetwork`

### 5. Network & Connectivity Monitoring

- `NetworkMonitor` singleton using `ConnectivityManager` callback → `Flow<Boolean> isOnline` with `distinctUntilChanged()`

### 6. Location Services

- `LocationManager` singleton wrapping `FusedLocationProviderClient` + `Geocoder` reverse geocoding
- Handles Android 13+ async API variant

---

## MVVM Architecture Analysis

### UI Layer (View)

| Component | Technology | Details |
|---|---|---|
| `MainActivity` | Activity + ViewBinding | `NavHostFragment` + `BottomNavigationView`; toggles nav visibility per destination |
| All screen Fragments | Fragment + ViewBinding | XML layouts, observe ViewModel `StateFlow`s |
| `ProjectAdapter` | `RecyclerView.Adapter` + `ListAdapter` | DiffUtil, status color coding, sync icon |
| `ExpenseAdapter` | `RecyclerView.Adapter` + `ListAdapter` | DiffUtil, type/status chips, location + receipt indicators |
| `AdvancedSearchBottomSheet` | `BottomSheetDialogFragment` | Composes `AdvancedFilters` bundle |
| `ReceiptCameraFragment` | Fragment | CameraX lifecycle, flash toggle, returns path via `FragmentResult` |

**State Observation Pattern:**

```kotlin
viewLifecycleOwner.lifecycleScope.launch {
    viewModel.projects.collectLatest { projects ->
        adapter.submitList(projects)
    }
}
```

### Presentation Layer (ViewModel)

| ViewModel | Key StateFlows | Responsibilities |
|---|---|---|
| `ProjectListViewModel` | `projects: StateFlow<List<Project>>` | Load all, search/filter, delete |
| `ProjectDetailViewModel` | `project: StateFlow<Project?>` | Load by ID via `SavedStateHandle["projectId"]` |
| `ProjectFormViewModel` | `ProjectFormState` (fields + validation + touched flags) | Full form validation, edit mode, save |
| `ExpenseListViewModel` | `expenses`, `totalExpense`, `expenseCount`, `project` | Load for project, aggregate totals |
| `ExpenseFormViewModel` | `ExpenseFormState`, `budgetExceeded`, `usdAmount` | Currency conversion, budget check, date validation |
| `SearchViewModel` | Combined Flow from debounce + advanced filters | `flatMapLatest` merge of basic + advanced + quick-status |
| `SyncViewModel` | `unSyncedCounts`, `syncState: StateFlow<SyncState>`, `syncProgress: Flow<SyncProgress>` | Orchestrates `SyncRepository`, exposes progress |

- ViewModels injected via `by viewModels()` or `by activityViewModels()`
- Repositories injected via constructor injection (Hilt)
- Coroutine dispatchers managed via `@IoDispatcher` from `DatabaseModule`

### Data Layer (Model / Repository)

| Repository | Data Sources | Key Operations |
|---|---|---|
| `ProjectRepository` | `ProjectDao` | CRUD, search, `getUnsyncedProjects()`, `markAsSynced()` |
| `ExpenseRepository` | `ExpenseDao` | CRUD, totals, `getAllUnsyncedExpenses()`, `markExpenseAsSynced()` |
| `SyncRepository` | `ProjectDao`, `ExpenseDao`, Supabase Postgrest, Storage | `syncAllProjects()` — full sync pipeline |

**Data Source Structure:**

```
Repository
  └── DAOs (Room) ← Flow<List<T>> from Room queries
         └── AppDatabase (v3, fallbackToDestructiveMigration)

Remote:
  ├── CurrencyApi (Retrofit) → Live USD exchange rates
  └── SupabaseClient (Postgrest + Storage) → Cloud sync
```

**Key DAO Queries:**

- `ProjectDao.advancedSearch()` — composite: name/description LIKE + date range + manager + status
- `ExpenseDao.getTotalExpenseForProject()` — SUM aggregate
- `ExpenseDao.observeUnsyncedExpenseCount()` — COUNT where `is_synced = 0`
- `ProjectDao.getUnsyncedProjects()` — batch upload source

---

## Tech Stack & Libraries

| Category | Library | Version | Purpose |
|---|---|---|---|
| **Language** | Kotlin | 1.9.22 | Primary language |
| **Build** | Gradle (Kotlin DSL) | 8.13.2 | Build system |
| **Build** | KSP | 1.9.22-1.0.17 | Kotlin Symbol Processing |
| **DI** | Hilt | 2.50 | Dependency injection |
| **Database** | Room | 2.6.1 | Local SQLite persistence |
| **Navigation** | Navigation Component | 2.7.6 + SafeArgs | Fragment navigation |
| **Networking** | Retrofit | 2.9.0 | Currency API calls |
| **Networking** | OkHttp | 2.3.12 | HTTP client |
| **Networking** | Supabase Kotlin SDK | 2.6.1 (BOM) | Postgrest + Storage + Realtime |
| **Serialization** | Kotlinx Serialization | 1.9.22 | JSON for Supabase |
| **Coroutines** | Kotlinx Coroutines | 1.7.3 | Async operations |
| **Camera** | CameraX | 1.3.1 | Receipt photo capture |
| **Location** | Play Services Location | (transitive) | GPS + geocoding |
| **Testing** | MockK | 1.13.9 | Unit test mocking |
| **Testing** | Coroutines Test | 1.7.3 | Coroutine testing |

**Target SDK:** 34 | **Min SDK:** 26 | **JVM Target:** 17

---

## Project Structure

```
ExpensesTrackerAdmin/
├── build.gradle.kts              ← Root build config
├── settings.gradle.kts           ← Project include & repository config
├── gradle.properties             ← AndroidX, Jetifier, Kotlin settings
├── gradlew / gradlew.bat         ← Gradle wrapper scripts
└── app/
    ├── build.gradle.kts           ← App-level build config (all dependencies)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── java/com/expensetracker/admin/
        │   │   ├── ExpenseTrackerApp.kt        ← @HiltAndroidApp
        │   │   ├── data/
        │   │   │   ├── local/
        │   │   │   │   ├── dao/               ← Room DAOs
        │   │   │   │   ├── database/           ← AppDatabase
        │   │   │   │   └── entity/            ← Room Entities
        │   │   │   ├── remote/
        │   │   │   │   └── CurrencyApi.kt      ← Retrofit API
        │   │   │   └── repository/             ← Repositories + Sync
        │   │   ├── di/                        ← Hilt DI Modules
        │   │   ├── domain/model/               ← Domain Models + Mappers
        │   │   ├── ui/
        │   │   │   ├── MainActivity.kt
        │   │   │   ├── project/                ← Project screens
        │   │   │   ├── expense/                ← Expense screens
        │   │   │   ├── search/                ← Search screens
        │   │   │   └── sync/                  ← Sync screens
        │   │   └── util/                      ← Utilities
        │   └── res/
        │       ├── layout/                     ← 10 layout XML files
        │       ├── navigation/nav_graph.xml    ← Navigation graph
        │       ├── values/                     ← colors, themes, strings
        │       ├── drawable/                   ← 15 vector drawables
        │       ├── menu/                       ← Bottom nav menu
        │       ├── anim/                      ← 4 slide animations
        │       └── xml/                       ← network_security_config, file_paths
        └── test/                               ← Unit tests
```

---

## Database Schema

```
AppDatabase (v3)
├── projects ──────────────────────────────────────────
│   PK: project_id (UUID String)
│   Required: project_code, project_name, description,
│             start_date, end_date, project_manager,
│             project_status, project_budget,
│             created_at, updated_at
│   Optional: special_requirements, client_department
│   Sync: is_synced (Bool), last_synced_at (Long)
│
└── expenses ──────────────────────────────────────────
    PK: expense_id (UUID String)
    FK → projects.project_id (CASCADE delete)
    Required: project_id, date_of_expense, amount,
              currency, amount_usd, expense_type,
              payment_method, claimant, payment_status,
              created_at, updated_at
    Optional: description, location, receipt_image_path,
              latitude, longitude
    Sync: is_synced (Bool), last_synced_at (Long)
```

---

## Navigation Graph

```
projectList (start)
    ├── → projectDetail {projectId}
    │        ├── → projectForm {projectId?}   (edit mode)
    │        └── → expenseList {projectId}
    │                 └── → expenseForm {projectId, expenseId?}
    │                          └── → receiptCamera
    ├── → projectForm {}          (create mode)
    └── → search
              └── → projectDetail {projectId}

sync  (bottom nav — no outgoing actions)
```

---

## Key Files Reference

| Layer | File | Purpose |
|---|---|---|
| **App Entry** | `ExpenseTrackerApp.kt` | `@HiltAndroidApp` |
| **Entities** | `ProjectEntity.kt`, `ExpenseEntity.kt` | Room table definitions |
| **DAOs** | `ProjectDao.kt`, `ExpenseDao.kt` | Database query interfaces |
| **Database** | `AppDatabase.kt` | Room database (version 3) |
| **Repositories** | `ProjectRepository.kt`, `ExpenseRepository.kt`, `SyncRepository.kt` | Data coordination |
| **API** | `CurrencyApi.kt` | Retrofit currency exchange interface |
| **DI** | `DatabaseModule.kt`, `SupabaseModule.kt`, `NetworkModule.kt` | Hilt provider modules |
| **Domain Models** | `Project.kt`, `Expense.kt`, `SyncModels.kt` | Business entities + enums |
| **Mappers** | `ProjectMapper.kt`, `ExpenseMapper.kt` | Entity ↔ Domain bidirectional mapping |
| **Utils** | `NetworkMonitor.kt`, `LocationManager.kt`, `ReceiptImageManager.kt` | Singleton infrastructure |
| **ViewModels** | `*ViewModel.kt` (7 files) | Presentation logic |
| **Fragments** | `*Fragment.kt` (9 files) | UI screens |
| **Adapters** | `ProjectAdapter.kt`, `ExpenseAdapter.kt` | RecyclerView list rendering |
| **Navigation** | `nav_graph.xml` | Fragment navigation graph |
| **Build** | `build.gradle.kts` (root + app) | All dependencies + config |
| **Manifest** | `AndroidManifest.xml` | Permissions + component declarations |

---

## AndroidManifest Permissions

| Permission | Purpose |
|---|---|
| `INTERNET` | API calls, Supabase sync |
| `ACCESS_NETWORK_STATE` | `NetworkMonitor` connectivity check |
| `CAMERA` | Receipt photo capture (feature not required) |
| `ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION` | Auto-fill expense location |

**Components declared:**
- `MainActivity` — `MAIN` / `LAUNCHER` intent filter
- `FileProvider` — authority `${applicationId}.fileprovider`, paths from `@xml/file_paths`
