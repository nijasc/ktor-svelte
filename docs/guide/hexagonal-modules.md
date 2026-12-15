# Hexagonal modules

The setup script splits the backend into hexagons: the domain in the middle, use cases around it, and Ktor and the database at the edge. It offers two layouts. Feature modules give every feature its own `domain`, `application` and `adapters` modules. [Layers](#layers-for-mid-sized-apps) keep five modules for the whole app, which suits mid-sized apps that do not need a module per feature. This page explains both, the rules between the layers, and how to grow them.

## Create it

Feature modules are the default in the [setup script](getting-started.md). Name your features to get example code for each, or start without any:

```bash
curl -fsSL https://raw.githubusercontent.com/nijasc/ktor-svelte/main/scripts/setup.sh | sh -s -- --yes --name=shop --features=catalog,orders --aggregate-catalog=Product --auth
```

| Question | Flag | Default |
|---|---|---|
| Layout | `--architecture` | `features`, or `layers` for [five modules](#layers-for-mid-sized-apps) |
| Features | `--features` | none |
| Main aggregate of each feature, only as a flag | `--aggregate-<feature>` | The name without a trailing `s`, capitalized |

Without features, you get the modules with their shared code, the `ApplicationTest` and the `ArchitectureTest`, ready for your first feature. `--architecture=single` keeps the whole backend in one module instead. The older `--hexagonal` and `--no-hexagonal` flags still work.

## The layout

```text
shop/
  app/                        the only starter
    Application.kt            main(), install(Svelte), each feature's routes
    Wiring.kt                 an adapter for every port, and the use cases
  kernel/                     DomainException and, with --auth, UserId. No dependencies
  platform/                   Settings.kt, Errors.kt, Database.kt and, with --auth, Sessions.kt
  features/
    catalog/
      domain/                 module: Product, ProductName and their rules
      application/            module: the Products port, CreateProduct and ListProducts, and their tests
      adapters/               module: ProductRoutes.kt with its DTOs in web, InMemoryProducts and
                              ExposedProducts in persistence, and ProductsContract run against both
    orders/                   domain, application and adapters modules
    auth/                     with --auth: domain, application and adapters modules
  build-logic/                kotlin-conventions and ktor-routes-conventions
  frontend/                   with a page per feature, such as /catalog
```

Every feature is three Gradle modules, `:features:catalog:domain`, `:features:catalog:application` and `:features:catalog:adapters`, and each one only has the module below it on its classpath. Gradle enforces the layers: `domain` has no Ktor and no Exposed, so an `io.ktor` import there does not compile, and `application` cannot see an adapter. There is no `src/main/kotlin` in the project root: `app` is the only module that starts anything.

| Module | Depends on |
|---|---|
| `features:catalog:domain` | `kernel` |
| `features:catalog:application` | `features:catalog:domain`, and in its tests `features:catalog:adapters` for the in-memory adapter |
| `features:catalog:adapters` | `features:catalog:application`, `platform` |
| `app` | every feature's `adapters` |

| Module or layer | Holds | May use |
|---|---|---|
| `kernel` | `DomainException`, `UserId` and other pure building blocks | Nothing |
| `domain` | Aggregates, value objects and their rules | `kernel` |
| `application` | Use cases and the ports they need | `domain`, `kernel` |
| `adapters` | Routes, DTOs, database code, clients for other systems | Its own feature, `platform` |
| `platform` | Settings, error responses, the database connection, the session | `kernel`, Ktor, Exposed |
| `app` | `Wiring.kt` and `Application.kt` | Every module |

`kernel` has no dependencies at all, so it can never pull Ktor or Exposed into the domain.

## Use cases and ports

A use case is one class that does one thing, named for it, with a single `invoke`. There are no services, stores or repositories:

```kotlin no-check
class CreateProduct(
    private val products: Products,
) {
    suspend operator fun invoke(name: String): Product {
        val product = Product(ProductId(Uuid.random()), name.trim())
        products.add(product)
        return product
    }
}
```

The port it needs is an interface in `application`, named as a plural noun:

```kotlin no-check
interface Products {
    suspend fun add(product: Product)

    suspend fun all(): List<Product>
}
```

Values with rules of their own are value classes that check themselves when they are created, so a `Product` can never hold a blank name:

```kotlin no-check
@JvmInline
value class ProductName(
    val value: String,
) {
    init {
        if (value.isBlank()) throw DomainException.Invalid("A product needs a name.")
        if (value.length > MAX_LENGTH) throw DomainException.Invalid("The name of a product has at most $MAX_LENGTH characters.")
    }

    companion object {
        const val MAX_LENGTH = 200
    }
}
```

`DomainException` in `kernel` is sealed, and `platform` answers each kind with its status, so the domain never knows about HTTP:

| Kind | Status | Thrown when |
|---|---|---|
| `DomainException.Invalid` | 422 | A rule of the domain is broken |
| `DomainException.NotFound` | 404 | The thing asked for does not exist |
| `DomainException.Conflict` | 409 | It clashes with what exists, such as a taken username |
| `DomainException.Forbidden` | 403 | The user may not do it |

A path under `/api` that no route answers gets the same JSON problem with 404, so the frontend always reads an error the same way.

The DTO in `adapters/web` still carries `@JsonSchema` limits taken from the domain, such as `ProductName.MAX_LENGTH`, so the browser checks the same rules before it sends anything. New ids are `kotlin.uuid.Uuid`, which the convention plugin opts in to for every module.

## Owners and sessions

With `--auth`, every aggregate belongs to the user who created it. The routes sit in `authenticate(SESSION)`, the use cases take the `UserId`, and the port only returns what that owner has:

```kotlin no-check
authenticate(SESSION) {
    route("/api/catalog") {
        get {
            call.respond(listProducts(call.userId()).map { it.toView() })
        }
    }
}
```

Features must not depend on each other, so the session lives in `platform`, not in `auth`. `platform/Sessions.kt` installs the signed session cookie and offers `call.userId()`, `call.startSession(...)` and `call.endSession()`. The `auth` feature only checks passwords and starts or ends sessions. `UserId` lives in `kernel`, so every domain can name an owner.

## Settings

`platform/Settings.kt` reads every setting once at start with ktor-svelte's [`environment { }`](../features/runtime-config.md#environment-variables), from the environment and then the nearest `.env`. A missing or wrong variable stops the app with a table of everything to fix, and `main()` hands each module the settings it needs:

```kotlin no-check
fun main() {
    val settings = Settings.fromEnvironment()
    embeddedServer(Netty, port = settings.port) { module(settings) }.start(wait = true)
}
```

`svelteGenerateTs` and `svelteVerifyTs` start the app without a `.env` in CI, and `environment { }` lets them through, so only a real start fails on a missing setting. Add a new setting to `Settings.kt`, and to `.env.example`.

## How a request flows

`POST /api/catalog` goes through every layer once:

1. `productRoutes` in `adapters/web` receives `NewProduct`, a DTO that ktor-svelte validates like any other.
2. It calls the `CreateProduct` use case.
3. The use case builds a `Product`, which checks its own rules, and saves it through the `Products` port.
4. `ExposedProducts` in `adapters/persistence`, or `InMemoryProducts` without Postgres, stores it.
5. The route answers with `ProductView`, so the domain class never becomes your API.

```kotlin no-check
fun Route.catalogRoutes(
    createProduct: CreateProduct,
    listProducts: ListProducts,
) {
    route("/api/catalog") {
        get {
            call.respond(listProducts().map { it.toView() })
        }
        post {
            val request = call.receive<NewProduct>()
            call.respond(HttpStatusCode.Created, createProduct(request.name).toView())
        }
    }
}
```

## Wiring

`app/Wiring.kt` is the only place that knows which adapter fills which port. It builds every use case once:

```kotlin no-check
class Wiring(
    products: Products,
) {
    val createProduct = CreateProduct(products)
    val listProducts = ListProducts(products)

    companion object {
        fun inMemory(): Wiring = Wiring(InMemoryProducts())

        fun exposed(): Wiring = Wiring(ExposedProducts())
    }
}
```

`Application.kt` hands the use cases to each feature's routes:

```kotlin no-check
fun Application.module() {
    configureDatabase()
    app(Wiring.exposed())
}

fun Application.app(wiring: Wiring) {
    install(Svelte) { generateTs = true }
    configureErrors()
    routing {
        catalogRoutes(wiring.createProduct, wiring.listProducts)
    }
}
```

Tests call `app(Wiring.inMemory())`, so they run the whole app without a database. With `--auth`, `app` also takes the session settings, so a test can turn off secure cookies.

## Talking between features

Features never depend on each other. When orders needs a product name, give orders a port of its own, such as `ProductNames`, and let `Wiring.kt` plug in an adapter that calls the catalog's use case. Each feature then stays free to change its insides, and the dependency is visible in one place.

## The rules are tested

`app/src/test/kotlin/ArchitectureTest.kt` checks the rules with [Konsist](https://docs.konsist.lemonappdev.com) on every `./gradlew check`:

- the domain imports nothing from `application`, `adapters`, `platform`, Ktor, Exposed or kotlinx.serialization
- use cases import no adapters and no framework
- no feature imports another feature
- `kernel` imports nothing else, and `platform` knows no feature

## The TypeScript client sees every module

`generateTs` builds the client from Ktor's OpenAPI model, and the request and response types come from Ktor's compiler plugin. That plugin normally comes with the Ktor Gradle plugin, which also adds the `application` plugin and a fat JAR to whatever module applies it. So `adapters` modules apply `ktor-routes-conventions` from `build-logic` instead. It adds only the compiler plugin, with the same OpenAPI options as the app:

```kotlin no-check
plugins {
    id("ktor-routes-conventions")
}

dependencies {
    api(projects.features.catalog.application)
    api(projects.platform)
}
```

Put a route in a module without it, and its request and response types are missing from `types.ts`.

## Generated enums in the domain

The generated `AppLanguage`, `AppTheme` and `LucideIcon` are compiled apart from the rest of `app`, so a domain or adapter module can use them without seeing `app`. Depend on that part only:

```kotlin no-check
dependencies {
    implementation(projects.app) {
        capabilities { requireFeature("svelte-types") }
    }
}
```

With layers, depend on `projects.bootstrap` instead. `Messages`, `FrontendRoutes` and the `ApplicationCall` extensions stay in `app`. See [Use the enums in other modules](../features/frontend-libraries.md#use-the-enums-in-other-modules).

## Add a feature

1. Copy a feature, such as `features/catalog`, with its three modules to `features/billing`, and rename the packages, the classes and the `projects.features.catalog` accessors in the three build files. Without a feature to copy, create the three modules: `domain` depends on `projects.kernel`, `application` on its `domain`, and `adapters` applies `ktor-routes-conventions` and depends on its `application` and `projects.platform`.
2. Add `include(":features:billing:domain", ":features:billing:application", ":features:billing:adapters")` to `settings.gradle.kts`.
3. Add `implementation(projects.features.billing.adapters)` to `app/build.gradle.kts`.
4. Build its use cases in `Wiring.kt` and add its routes in `Application.kt`.
5. Add a page in `frontend/src/routes/billing`.

Modules depend on each other through type-safe project accessors and on libraries through `gradle/libs.versions.toml`, so the build files hold no versions and no module paths as text.

## Layers for mid-sized apps

A module per feature pays off when features grow large or teams own them. For a mid-sized app, `--architecture=layers` keeps the same hexagon in five modules:

```bash
curl -fsSL https://raw.githubusercontent.com/nijasc/ktor-svelte/main/scripts/setup.sh | sh -s -- --yes --name=shop --architecture=layers --features=catalog,orders --aggregate-catalog=Product --auth
```

```text
shop/
  bootstrap/                  the only starter: Application.kt, Wiring.kt, Settings.kt, Env.kt,
                              ApplicationTest and ArchitectureTest
  api/                        Errors.kt, Sessions.kt with --auth, and catalog/ with ProductRoutes.kt and its DTOs
  app/                        catalog/ with CreateProduct, ListProducts and their tests
  infrastructure/             catalog/ with InMemoryProducts, ExposedProducts and ProductsContract,
                              and Database.kt with Postgres
  domain/                     DomainException, UserId with --auth, and catalog/ with Product,
                              ProductName and the Products port
  build-logic/                kotlin-conventions and ktor-routes-conventions
  frontend/                   with a page per feature, such as /catalog
```

| Module | Holds | Depends on |
|---|---|---|
| `domain` | Entities, value objects, ports and `DomainException` | Nothing |
| `app` | Use cases | `domain`, and in its tests `infrastructure` for the in-memory adapters |
| `api` | Routes, DTOs, error responses and the session | `app` |
| `infrastructure` | Adapters for the ports, tables and the database connection | `domain` |
| `bootstrap` | `main()`, settings and `Wiring.kt` | `api`, `infrastructure` |

`api` never sees `infrastructure`, so a route cannot reach the database past a use case, and Gradle stops it at compile time. Only `bootstrap` sees both and plugs an adapter into every port. The ports live in `domain`, next to the entities they speak about, so `infrastructure` implements them without knowing the use cases.

Features are packages, not modules: `catalog` is a package in `domain`, `app`, `api` and `infrastructure`. To add one, add a package of its name to each module, build its use cases in `Wiring.kt` and add its routes in `Application.kt`. `bootstrap/src/test/kotlin/ArchitectureTest.kt` checks with Konsist that each layer uses only the layers below it, that `domain` and `app` import no framework, that `api` never touches Exposed, that `infrastructure` uses no kotlinx.serialization and no Ktor outside `Database.kt`, and that no feature package imports another.

Everything else on this page holds for layers too: use cases, ports, `DomainException`, settings, owners and contract tests work the same, only in other modules.

## Tests

Use cases need neither Ktor nor a database, so their tests use the in-memory adapters, as `CreateProductTest` shows. `ApplicationTest` drives the whole app with Ktor's `testApplication`.

Every adapter of a port must behave the same, so the tests for a port are written once, as an abstract contract, and run against each adapter:

```kotlin no-check
abstract class ProductsContract {
    protected abstract fun empty(): Products

    @Test
    fun `an added product comes back`() = runBlocking { ... }
}

class InMemoryProductsTest : ProductsContract() {
    override fun empty(): Products = InMemoryProducts()
}
```

With Postgres, `ExposedProductsTest` runs the same contract against a real database in [Testcontainers](https://testcontainers.com). It is skipped when Docker is not running, so `./gradlew check` still works without it. Test the app with the frontend as in [Checks and tooling](checks-and-tooling.md).
