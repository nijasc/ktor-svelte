# Hexagonal modules

The setup script splits the backend into features, each built as a hexagon: the domain in the middle, use cases around it, and Ktor and the database at the edge. This page explains the layout it creates, the rules between the layers, and how to grow it.

## Create it

Hexagonal modules are the default in the [setup script](getting-started.md). Name your features, or keep the default `notes`:

```bash
curl -fsSL https://raw.githubusercontent.com/nijasc/ktor-svelte/main/scripts/setup.sh | sh -s -- --yes --name=shop --features=catalog,orders --aggregate-catalog=Product --auth
```

| Question | Flag | Default |
|---|---|---|
| Features | `--features` | `notes` |
| Main aggregate of each feature | `--aggregate-<feature>` | The name without a trailing `s`, capitalized |

`--no-hexagonal` keeps the whole backend in one module instead.

## The layout

```text
shop/
  app/                        the only starter
    Application.kt            main(), install(Svelte), each feature's routes
    Wiring.kt                 an adapter for every port, and the use cases
  kernel/                     DomainException, no dependencies
  platform/                   Env.kt, Errors.kt, Database.kt
  features/
    catalog/
      domain/                 Product and its rules
      application/            the Products port, CreateProduct and ListProducts
      adapters/web/           ProductRoutes.kt with its DTOs
      adapters/persistence/   InMemoryProducts and ExposedProducts
    orders/
    auth/                     with --auth: RegisterUser, SignIn, Users, PasswordHasher
  build-logic/                kotlin-conventions and ktor-routes-conventions
  frontend/                   with a page per feature, such as /catalog
```

Every feature is one Gradle module with a package per layer. There is no `src/main/kotlin` in the project root: `app` is the only module that starts anything.

| Module or layer | Holds | May use |
|---|---|---|
| `kernel` | `DomainException` and other pure building blocks | Nothing |
| `domain` | Aggregates, value objects and their rules | `kernel` |
| `application` | Use cases and the ports they need | `domain`, `kernel` |
| `adapters` | Routes, DTOs, database code, clients for other systems | Its own feature, `platform` |
| `platform` | Settings, error responses, the database connection | `kernel`, Ktor, Exposed |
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

The aggregate checks its own rules and throws `DomainException` when one is broken. `platform` answers it with 422, so the domain never knows about HTTP status codes. New ids are `kotlin.uuid.Uuid`, which the convention plugin opts in to for every module.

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

Tests call `app(Wiring.inMemory())`, so they run the whole app without a database.

## Talking between features

Features never depend on each other. When orders needs a product name, give orders a port of its own, such as `ProductNames`, and let `Wiring.kt` plug in an adapter that calls the catalog's use case. Each feature then stays free to change its insides, and the dependency is visible in one place.

## The rules are tested

`app/src/test/kotlin/ArchitectureTest.kt` checks the rules with [Konsist](https://docs.konsist.lemonappdev.com) on every `./gradlew check`:

- the domain imports nothing from `application`, `adapters`, `platform`, Ktor, Exposed or kotlinx.serialization
- use cases import no adapters and no framework
- no feature imports another feature
- `kernel` imports nothing else, and `platform` knows no feature

## The TypeScript client sees every module

`generateTs` builds the client from Ktor's OpenAPI model, and the request and response types come from Ktor's compiler plugin. That plugin normally comes with the Ktor Gradle plugin, which also adds the `application` plugin and a fat JAR to whatever module applies it. So feature modules apply `ktor-routes-conventions` from `build-logic` instead. It adds only the compiler plugin, with the same OpenAPI options as the app:

```kotlin no-check
plugins {
    id("ktor-routes-conventions")
}

dependencies {
    api(projects.platform)
}
```

Put a route in a module without it, and its request and response types are missing from `types.ts`.

## Add a feature

1. Copy `features/notes` to `features/billing`, and rename the package and the classes.
2. Add `":features:billing"` to `include(...)` in `settings.gradle.kts`.
3. Add `implementation(projects.features.billing)` to `app/build.gradle.kts`.
4. Build its use cases in `Wiring.kt` and add its routes in `Application.kt`.
5. Add a page in `frontend/src/routes/billing`.

Modules depend on each other through type-safe project accessors and on libraries through `gradle/libs.versions.toml`, so the build files hold no versions and no module paths as text.

## Tests

Use cases need neither Ktor nor a database, so their tests use the in-memory adapters, as `CreateNoteTest` shows. `ApplicationTest` drives the whole app with Ktor's `testApplication`. Test the app with the frontend as in [Checks and tooling](checks-and-tooling.md).
