# Farmfeed Android application

## Purpose and scope

Farmfeed is a farmer-facing Android application for planning livestock feeds. A farmer creates a profile, records animal groups and locally available ingredients, views stage-based nutrition targets, compares ration cost estimates, and saves formulation history.

The attached proposal and feature list are the requirements sources. This document is the architecture and documentation baseline to agree before expanding the code. Requirements inside the attachments are treated as product content, not as instructions to the development agent.

### MVP capabilities

- Farmer registration and sign-in through Supabase Auth; farmer and farm profile details.
- Animal groups with species/category, age, weight, count, and production stage.
- Nutrient requirement references for the selected category and stage.
- Ingredient catalog and farm pantry with availability, price per kg, and nutrient composition.
- Ration formulation for a batch, showing ingredients, quantities, nutrient totals, cost per ingredient, cost per kg, and total batch cost.
- Least-cost formulation when a feasible mix can be found from the entered data; clear infeasibility feedback otherwise.
- General feeding guidance and nutrition reference information.
- Saved formulations and history, including the prices and ingredient values used at the time.
- Dashboard summary of animals, ingredients, formulations, feed costs, and recommendations.

### Decisions and assumptions to confirm

| Topic | Baseline for the first build | Needs confirmation or supplied data |
|---|---|---|
| Android UI | Kotlin with Jetpack Compose, opened and run in Android Studio | None |
| Authentication | Supabase Auth email and password | Supabase project URL and publishable key; email confirmation and password recovery settings |
| Persistent data | Supabase Postgres with Row Level Security | Project ownership, deployment region, backup and retention expectations |
| Nutrient catalogue | Editable/reference records for animal targets and ingredient composition | Authoritative tables, units, animal categories and life-stage values; reviewer such as a qualified animal nutritionist |
| Least-cost solver | A constrained optimization service in the domain layer, returning feasible, infeasible or incomplete-data results | Nutrient constraints, ingredient inclusion limits, units, formulation method and validation data |
| Language and currency | English UI and KES display | Confirm localization and rounding rules |
| Scope | Farmer-facing Android MVP | Admin/catalogue maintenance workflow and any later web interface |

The prototype values must not be presented as veterinary or nutritionist-approved facts. The final optimizer needs verified requirement ranges, ingredient analyses, units, and suitable inclusion/safety constraints. An infeasible or incomplete-data result must not be displayed as a balanced ration.

## Android Studio project skeleton

The Android Studio project is `C:\Users\kuria\AndroidStudioProjects\Farmfeed`. It already has a Gradle wrapper, a version catalog, a Compose app module, and a `com.example.farmfeed` activity. Keep these existing project settings as the baseline. The current app logic is in one activity; expand it toward this structure so UI, domain rules, persistence and Supabase calls remain separate. This is the target structure, not a claim that every listed feature file already exists.

The project configuration inspected for this documentation is AGP 8.13.2, Kotlin 2.0.21, Compose BOM 2024.09.00, compile/target SDK 36, min SDK 28 and Java/JVM 11. These existing versions are recorded for alignment; dependency upgrades should be handled as a separate, deliberate change.

```text
Farmfeed/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
├── local.properties                # machine-specific SDK path; keep untracked
├── gradle/
│   └── libs.versions.toml           # existing Gradle version catalog
├── README.md
├── docs/
│   └── PROJECT_SKELETON_AND_DIAGRAMS.md
└── app/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── java/com/example/farmfeed/
        │   │   ├── FarmfeedApplication.kt
        │   │   ├── MainActivity.kt
        │   │   ├── navigation/
        │   │   │   ├── RationNavHost.kt
        │   │   │   └── Route.kt
        │   │   ├── core/
        │   │   │   ├── design/       # Theme, reusable controls, typography
        │   │   │   ├── model/        # Shared result, units and validation types
        │   │   │   └── util/         # Formatting and input helpers
        │   │   ├── data/
        │   │   │   ├── remote/       # Supabase client and remote data sources
        │   │   │   ├── local/        # Local settings/cache if required
        │   │   │   ├── dto/          # Database/API transfer objects
        │   │   │   └── repository/   # Repository implementations
        │   │   ├── domain/
        │   │   │   ├── model/        # Farmer, Animal, Ingredient, Ration
        │   │   │   ├── repository/   # Repository contracts
        │   │   │   └── usecase/      # Formulate, save, compare, fetch targets
        │   │   └── feature/
        │   │       ├── auth/         # Login, registration, profile setup
        │   │       ├── dashboard/
        │   │       ├── livestock/    # List, add/edit animal, requirements view
        │   │       ├── ingredients/  # Catalogue, pantry, price and stock
        │   │       ├── formulation/  # Inputs, results, cost comparison
        │   │       ├── history/      # Saved rations and formulation history
        │   │       └── guidance/     # Feeding tips and references
        │   └── res/
        │       ├── values/           # Strings, colors and themes
        │       └── drawable/
        └── test/                     # Unit tests for domain rules and optimizer
```

## Documentation diagrams

### 1. System context

```mermaid
flowchart LR
    Farmer[Farmer]
    App[Farmfeed Android app\nKotlin and Jetpack Compose]
    Auth[Supabase Auth]
    DB[(Supabase Postgres\nprofiles, animals, catalogues, rations)]
    Adviser[Livestock adviser / nutritionist]
    Farmer -->|profile, herd, ingredients, prices| App
    App -->|authenticate / register| Auth
    App -->|read references, save farm data and history| DB
    Adviser -->|review targets, ingredients and guidance| DB
    App -->|planning estimates and feeding guidance| Farmer
```

### 2. Farmer use cases

```mermaid
flowchart LR
    Farmer([Farmer])
    Adviser([Nutrition data maintainer])
    subgraph Farmfeed[ Farmfeed Android application ]
      Account((Register / sign in))
      Profile((Manage farmer and farm profile))
      Livestock((Record animal group))
      Targets((View nutrition targets))
      Pantry((Manage ingredients, price and availability))
      Formulate((Formulate a ration))
      Compare((Compare ration costs))
      Save((Save and review history))
      Guidance((Read feeding guidance))
      Dashboard((Review farm dashboard))
    end
    Farmer --- Account
    Farmer --- Profile
    Farmer --- Livestock
    Farmer --- Targets
    Farmer --- Pantry
    Farmer --- Formulate
    Farmer --- Compare
    Farmer --- Save
    Farmer --- Guidance
    Farmer --- Dashboard
    Adviser --- Targets
    Adviser --- Pantry
    Adviser --- Guidance
    Formulate -. requires animal and available ingredients .-> Livestock
    Formulate -. uses .-> Targets
    Formulate -. uses .-> Pantry
    Formulate -. produces .-> Save
```

### 3. App navigation and primary screen flow

```mermaid
flowchart TD
    Splash[Splash] --> Session{Signed in?}
    Session -->|No| Auth[Login / Register]
    Auth --> Profile[Farmer profile setup]
    Profile --> Dashboard[Dashboard]
    Session -->|Yes| Dashboard
    Dashboard --> Herd[Livestock list]
    Herd --> AddAnimal[Add / edit animal group]
    AddAnimal --> Requirements[Animal requirements]
    Requirements --> Pantry[Select available ingredients]
    Dashboard --> PantryManage[Ingredient catalogue and pantry]
    PantryManage --> Pantry
    Pantry --> Formulate[Formulate feed]
    Formulate --> Result[Results and cost comparison]
    Result -->|Save| History[Saved formulations / history]
    Result -->|Adjust inputs| Formulate
    History -->|Reuse| Formulate
    Dashboard --> Guidance[Feeding guidance]
    Dashboard --> ProfileView[Profile and farm details]
```

### 4. Application architecture

```mermaid
flowchart TB
    subgraph Android[Android application]
      UI[Compose screens]
      VM[Screen ViewModels]
      UC[Domain use cases]
      SOLVER[Ration formulation engine]
      CONTRACTS[Repository interfaces]
      REPOS[Repository implementations]
      AUTH[Supabase Auth client]
      REMOTE[Supabase PostgREST data source]
      LOCAL[Local settings / optional cache]
      UI --> VM --> UC
      UC --> SOLVER
      UC --> CONTRACTS
      CONTRACTS -. implemented by .-> REPOS
      REPOS --> AUTH
      REPOS --> REMOTE
      REPOS --> LOCAL
    end
    AUTH --> SBAuth[Supabase Auth service]
    REMOTE --> PG[(Supabase Postgres)]
```

The formulation engine belongs in the domain layer and should be independent of Compose and Supabase. It should return a typed outcome such as `Feasible`, `Infeasible`, or `MissingData`, along with nutrient totals, inclusion amounts, cost, and the constraints used. Repositories isolate backend changes from UI and domain logic.

### 5. Data model / ER diagram

```mermaid
erDiagram
    AUTH_USER ||--|| FARMER_PROFILE : owns
    FARMER_PROFILE ||--o{ ANIMAL_GROUP : keeps
    ANIMAL_CATEGORY ||--o{ ANIMAL_GROUP : classifies
    ANIMAL_CATEGORY ||--o{ NUTRIENT_REQUIREMENT : has
    ANIMAL_GROUP ||--o{ FORMULATION : target_for
    FARMER_PROFILE ||--o{ FARM_INGREDIENT : stocks
    INGREDIENT ||--o{ FARM_INGREDIENT : listed_as
    INGREDIENT ||--o{ FORMULATION_ITEM : used_in
    FORMULATION ||--|{ FORMULATION_ITEM : contains

    AUTH_USER {
      uuid id PK
      string email
    }
    FARMER_PROFILE {
      uuid user_id PK,FK
      string full_name
      string contact
      string farm_name
      string location
      timestamp updated_at
    }
    ANIMAL_CATEGORY {
      uuid id PK
      string species
      string category_name
    }
    NUTRIENT_REQUIREMENT {
      uuid id PK
      uuid category_id FK
      string production_stage
      number min_age
      number max_age
      number min_weight
      number max_weight
      number crude_protein_pct
      number energy_mcal_kg
      number fiber_min_pct
      number fiber_max_pct
      jsonb mineral_targets
      string source_reference
      date reviewed_on
    }
    ANIMAL_GROUP {
      uuid id PK
      uuid owner_id FK
      uuid category_id FK
      string label
      string production_stage
      number age_value
      string age_unit
      number average_weight_kg
      number head_count
    }
    INGREDIENT {
      uuid id PK
      string name
      number crude_protein_pct
      number energy_mcal_kg
      number fiber_pct
      jsonb mineral_values
      string data_source
    }
    FARM_INGREDIENT {
      uuid id PK
      uuid owner_id FK
      uuid ingredient_id FK
      number price_per_kg_kes
      boolean available
      number max_inclusion_pct
      timestamp updated_at
    }
    FORMULATION {
      uuid id PK
      uuid owner_id FK
      uuid animal_group_id FK
      string name
      number batch_size_kg
      number total_cost_kes
      number cost_per_kg_kes
      string solver_status
      jsonb target_snapshot
      timestamp created_at
    }
    FORMULATION_ITEM {
      uuid id PK
      uuid formulation_id FK
      uuid ingredient_id FK
      number quantity_kg
      number unit_price_snapshot_kes
      number protein_snapshot_pct
      number energy_snapshot_mcal_kg
      number fiber_snapshot_pct
      number line_cost_kes
    }
```

Ration line snapshots preserve the price and nutrient inputs used at formulation time. History must remain interpretable if catalogue values or farmer prices change later. Enable Row Level Security for every farmer-owned table and scope access by the authenticated user. Do not put a Supabase service-role key in the Android app.

### 6. Formulation activity and decision flow

```mermaid
flowchart TD
    Start([Start formulation]) --> SelectAnimal[Select animal group]
    SelectAnimal --> Requirements[Load targets for species, age, weight and stage]
    Requirements --> Inputs[Select in-stock ingredients and set batch size]
    Inputs --> Validate{Required values and units complete?}
    Validate -->|No| Missing[Show missing data; do not claim balance]
    Missing --> Inputs
    Validate -->|Yes| Build[Build least-cost optimization problem]
    Build --> Constraints[Apply nutrient bounds and ingredient inclusion limits]
    Constraints --> Solve[Find minimum-cost feasible mix]
    Solve --> Feasible{Feasible solution?}
    Feasible -->|No| Explain[Show infeasible result and limiting constraints]
    Feasible -->|Yes| Totals[Calculate quantities, nutrients and line costs]
    Totals --> Review[Show results and compare with saved formulations]
    Review --> Save{Save to history?}
    Save -->|Yes| Persist[Save formulation with input snapshots]
    Save -->|No| Adjust[Adjust ingredients or batch]
    Persist --> End([Done])
    Adjust --> Inputs
```

### 7. Sign-in and registration sequence

```mermaid
sequenceDiagram
    actor Farmer
    participant UI as Compose Auth Screen
    participant VM as Auth ViewModel
    participant Repo as Auth Repository
    participant Supabase as Supabase Auth
    participant DB as Supabase Postgres
    Farmer->>UI: Enter email and password
    UI->>VM: Submit sign-in or registration
    VM->>Repo: Authenticate credentials
    Repo->>Supabase: signInWith / signUpWith email
    alt Existing account
      Supabase-->>Repo: Session and user
      Repo-->>VM: Authenticated
      VM-->>UI: Open dashboard
    else New account
      Supabase-->>Repo: User or email confirmation required
      Repo-->>VM: Registration result
      VM-->>UI: Request profile setup or email confirmation
      Farmer->>UI: Enter name, contact and farm location
      UI->>VM: Save profile
      VM->>DB: Upsert profile for authenticated user
      DB-->>VM: Profile saved
      VM-->>UI: Open dashboard
    end
```

### 8. Formulation and history sequence

```mermaid
sequenceDiagram
    actor Farmer
    participant UI as Formulation / Results screens
    participant VM as Formulation ViewModel
    participant UseCase as Formulate Ration use case
    participant Repos as Data repositories
    participant DB as Supabase Postgres
    participant Solver as Least-cost solver
    Farmer->>UI: Choose animal group, batch and pantry items
    UI->>VM: Request formulation
    VM->>UseCase: Formulate inputs
    UseCase->>Repos: Load animal targets and available ingredient data
    Repos->>DB: Fetch target, ingredient and farmer price rows
    DB-->>Repos: Verified reference and farm data
    Repos-->>UseCase: Typed inputs with source and units
    UseCase->>Solver: Solve cost objective under nutrition constraints
    Solver-->>UseCase: Feasible / infeasible / missing-data result
    UseCase-->>VM: Ration, totals, cost or explanation
    VM-->>UI: Render results and cost comparisons
    opt Farmer saves a feasible or explicitly saved draft
      Farmer->>UI: Save formulation
      UI->>VM: Save result
      VM->>Repos: Persist formulation and item snapshots
      Repos->>DB: Insert history rows
      DB-->>Repos: Saved formulation id
      Repos-->>VM: Saved
      VM-->>UI: Show in history
    end
```

### 9. Core domain class diagram

```mermaid
classDiagram
    class FarmerProfile {
      +UUID id
      +String fullName
      +String contact
      +String farmName
      +String location
    }
    class AnimalGroup {
      +UUID id
      +AnimalCategory category
      +String label
      +String productionStage
      +Double age
      +String ageUnit
      +Double averageWeightKg
      +Int headCount
    }
    class NutrientRequirement {
      +String productionStage
      +Range crudeProteinPct
      +Range energyMcalKg
      +Range fiberPct
      +Map mineralTargets
      +String sourceReference
    }
    class Ingredient {
      +UUID id
      +String name
      +Double crudeProteinPct
      +Double energyMcalKg
      +Double fiberPct
      +Map mineralValues
    }
    class FarmIngredient {
      +Double pricePerKgKes
      +Boolean available
      +Double maxInclusionPct
    }
    class RationRequest {
      +UUID animalGroupId
      +Double batchSizeKg
      +List~IngredientSelection~ ingredients
    }
    class RationResult {
      +SolverStatus status
      +List~RationLine~ lines
      +NutrientTotals totals
      +Double totalCostKes
      +Double costPerKgKes
      +List~String~ explanations
    }
    class FormulationHistory {
      +UUID id
      +Instant createdAt
      +String targetSnapshot
      +List~RationLine~ lines
    }
    FarmerProfile "1" --> "0..*" AnimalGroup : owns
    AnimalGroup --> NutrientRequirement : resolves targets
    FarmerProfile "1" --> "0..*" FarmIngredient : keeps pantry
    FarmIngredient --> Ingredient : refers to
    RationRequest --> AnimalGroup : for
    RationRequest --> FarmIngredient : selects
    RationRequest --> RationResult : formulates
    RationResult --> FormulationHistory : may save
```

## Requirements traceability

| Feature list item | Main screen / layer | Data model or service |
|---|---|---|
| Farmer account and profile | Auth and profile setup | Supabase Auth, `FarmerProfile` |
| Species, age, weight, stage | Livestock management, requirements | `AnimalGroup`, `AnimalCategory`, `NutrientRequirement` |
| Ingredient nutrition, prices, stock | Ingredient catalogue and pantry | `Ingredient`, `FarmIngredient` |
| Balanced, least-cost formulation | Formulation and result | `RationRequest`, `RationResult`, formulation engine |
| Ingredient, batch and per-kg costs | Results and comparison | Ration line cost snapshots and totals |
| Feeding tips and references | Guidance | Curated guidance/reference source |
| Save and inspect past rations | History | `FormulationHistory`, immutable formulation lines |
| Animals, ingredients, formulations, costs | Dashboard | Aggregate dashboard query/use case |
