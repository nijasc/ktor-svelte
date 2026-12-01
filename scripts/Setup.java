import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class Setup {
    private static final String REPOSITORY = "https://raw.githubusercontent.com/nijasc/ktor-svelte";
    private static final String METADATA =
        "https://repo1.maven.org/maven2/io/github/nijasc/ktor-svelte-server/maven-metadata.xml";
    private static final Pattern PROJECT_NAME = Pattern.compile("[a-zA-Z][a-zA-Z0-9_-]*");
    private static final Pattern PACKAGE_NAME = Pattern.compile("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)*");
    private static final Pattern LOCALES = Pattern.compile("[a-z]{2,3}(-[A-Za-z0-9]{2,8})*(,[a-z]{2,3}(-[A-Za-z0-9]{2,8})*)*");
    private static final Pattern FEATURES = Pattern.compile("|none|[a-z][a-z0-9]*(,[a-z][a-z0-9]*)*");
    private static final Pattern AGGREGATE = Pattern.compile("[A-Z][A-Za-z0-9]*");
    private static final String LICENSE_TEXTS =
        "https://raw.githubusercontent.com/github/choosealicense.com/b851d0a602dc4db48a913cccd3a670b9183eeb09/_licenses/";
    private static final List<String> LICENSES = List.of("none", "MIT", "Apache-2.0", "BSD-3-Clause", "MPL-2.0", "GPL-3.0", "AGPL-3.0");
    private static final Pattern LICENSE_HOLDER = Pattern.compile("[^\\r\\n\\[\\]]+");
    private static final Pattern BRANCH_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._/-]*");
    private static final List<String> ARCHITECTURES = List.of("single", "layers", "features");
    private static final List<String> KOTLIN_KEYWORDS = List.of(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is", "null",
        "object", "package", "return", "super", "this", "throw", "true", "try", "typealias", "typeof", "val", "var", "when", "while");
    private static final List<String> FEATURE_MODULES = List.of("app", "features", "kernel", "platform");
    private static final List<String> LAYER_MODULES = List.of("bootstrap", "api", "app", "infrastructure", "domain");
    private static final List<String> RESERVED_FEATURES = List.of("app", "auth", "build", "features", "frontend", "gradle", "platform", "src");
    private static final List<String> RESERVED_LAYER_FEATURES = List.of("api", "app", "auth", "bootstrap", "domain", "infrastructure");
    private static final List<String> MANAGERS = List.of("bun", "pnpm", "npm", "yarn");
    private static final boolean WINDOWS = System.getProperty("os.name", "").startsWith("Windows");
    private static final Ui UI = new Ui();
    private static final Keys KEYS = new Keys();

    private final Map<String, String> flags;
    private final boolean acceptDefaults;
    private final BufferedReader input = new BufferedReader(new InputStreamReader(System.in));
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();

    private Setup(Map<String, String> flags) {
        this.flags = flags;
        this.acceptDefaults = flags.containsKey("yes");
    }

    public static void main(String[] arguments) {
        try {
            new Setup(parseFlags(arguments)).run();
        } catch (SetupException failure) {
            UI.failure(failure.getMessage());
            System.exit(1);
        } catch (Exception failure) {
            UI.failure("Setup failed: " + failure);
            System.exit(1);
        }
    }

    private static Map<String, String> parseFlags(String[] arguments) {
        Map<String, String> flags = new HashMap<>();
        for (String argument : arguments) {
            if (!argument.startsWith("--")) throw new SetupException("Unknown argument: " + argument);
            String body = argument.substring(2);
            int equals = body.indexOf('=');
            if (equals < 0) {
                flags.put(body, "true");
            } else {
                flags.put(body.substring(0, equals), body.substring(equals + 1));
            }
        }
        return flags;
    }

    private void run() throws Exception {
        long started = System.nanoTime();
        UI.banner();

        List<String> installed = MANAGERS.stream().filter(Setup::isOnPath).collect(Collectors.toList());
        if (installed.isEmpty()) {
            throw new SetupException("No package manager found. Install bun, pnpm, npm or yarn, then run this again.");
        }

        UI.section("Project");
        String name = ask("name", "Project name", "my-app", PROJECT_NAME, "Use letters, digits, dashes and underscores.");
        Path directory = Path.of(name).toAbsolutePath();
        if (Files.exists(directory)) {
            try (var entries = Files.list(directory)) {
                if (entries.findAny().isPresent()) throw new SetupException(directory + " already exists and is not empty.");
            }
        }
        String packageName = ask("package", "Kotlin package", "com.example.app", PACKAGE_NAME, "Use a package such as com.example.app.");
        String manager = choose("package-manager", "Package manager", installed);
        String license = choose("license", "License (none keeps all rights reserved)", LICENSES);
        String licenseHolder = license.equals("none") ? "" : ask("license-holder", "Copyright holder", gitUserName().orElse(name), LICENSE_HOLDER, "Enter a name for the copyright line.");
        UI.section("Frontend");
        boolean generateTs = confirm("generate-ts", "Generate a TypeScript client from your Ktor routes?", true);
        boolean daisy = confirm("daisy", "Add DaisyUI (includes Tailwind)?", true);
        boolean tailwind = daisy || confirm("tailwind", "Add Tailwind?", true);
        boolean lucide = confirm("lucide", "Add Lucide icons?", true);
        boolean i18n = confirm("i18n", "Add i18n?", false);
        List<String> locales = i18n
            ? Arrays.asList(ask("locales", "Languages, default first", "en,de", LOCALES, "Use tags such as en,de,pt-BR.").split(","))
            : List.of();
        String strategy = i18n ? choose("locale-strategy", "How is the language chosen?", List.of("Cookie", "UrlPrefix")) : "Cookie";
        UI.section("Backend");
        boolean auth = confirm("auth", "Add sign in with cookie sessions?", false);
        boolean database = confirm("database", "Add a Postgres database with Exposed?", false);
        boolean flyway = database && confirm("flyway", "Add Flyway migrations?", true);
        boolean exposedTime = database && confirm("exposed-time", "Add Exposed dates and times (timestamp, date and datetime columns)?", true);
        UI.section("Architecture");
        String architecture = chooseArchitecture();
        Hexagon hexagon = architecture.equals("single") ? null : askHexagon(auth, architecture.equals("layers"));
        if (hexagon != null && hexagon.modules().contains(accessor(name.replace('_', '-')).toLowerCase(Locale.ROOT))) {
            throw new SetupException("A project with " + architecture + " modules cannot be called " + name + ", because it has a module of that name. Pick another name, or add --architecture=single.");
        }
        boolean conventions = hexagon != null || confirm("conventions", "Add a convention plugin in build-logic, for multi-module projects?", false);
        UI.section("Workflow");
        boolean flatPackages = confirm("idea-ext", hexagon != null
            ? "Skip package folders, so each module's src/main/kotlin holds its package, such as " + packageName + (hexagon.layered() ? ".domain" : ".notes.domain") + " (uses the idea-ext plugin)?"
            : "Skip package folders, so IntelliJ treats src/main/kotlin as " + packageName + " (uses the idea-ext plugin)?", true);
        boolean actions = confirm("github-actions", "Add a GitHub Actions workflow?", true);
        boolean releasePlease = actions && confirm("release-please", "Add release-please, which sets the version and writes releases from your commit messages?", false);
        boolean commitCheck = confirm("conventional-commits", "Check commit messages for Conventional Commits in a local git hook?", releasePlease);
        boolean dependabot = confirm("dependabot", "Add Dependabot, which opens a pull request for dependency updates every week?", false);
        Railway railway = confirm("railway", "Deploy to Railway, with the infrastructure as code in .railway/railway.ts?", false) ? askRailway(releasePlease) : null;
        boolean docker = railway != null || confirm("docker", "Add a Dockerfile?", true);
        if (railway != null && flags.containsKey("no-docker")) UI.note("Railway builds the Dockerfile, so it is added anyway.");
        boolean agents = confirm("agents", "Prepare the project for agentic usage (AGENTS.md, CLAUDE.md and agent permissions)?", true);
        Extras extras = new Extras(agents, railway, exposedTime, license, licenseHolder);
        boolean liveTemplates = confirm("live-templates", "Install the ktor-svelte live templates into IntelliJ and WebStorm?", true);
        boolean git = isOnPath("git") && confirm("git", "Create a git repository?", true);
        Optional<List<String>> idea = findIntellij();
        boolean openIdea = flags.containsKey("open-idea") || (!acceptDefaults && idea.isPresent() && confirm("open-idea", "Open the project in IntelliJ when it is ready?", true));

        UI.section("Creating " + name);
        Versions versions = UI.step(flags.containsKey("local-build") ? "Reading the local build" : "Finding the latest release", this::resolveVersions);
        UI.note("ktor-svelte " + versions.release);
        newerRelease(versions.release).ifPresent(latest -> UI.warn(
            "ktor-svelte " + latest + " is out. Leave out --version to use it, or pass --version=" + latest + "."));

        if (flags.containsKey("dry-run")) {
            Path preview = Files.createTempDirectory("ktor-svelte-dry-run");
            try {
                Path planned = preview.resolve(name);
                UI.step("Planning the project files", () -> {
                    writeProjectFiles(planned, name, packageName, manager, versions, generateTs, daisy, tailwind, lucide, i18n, locales, strategy,
                        auth, database, flyway, flatPackages, hexagon, conventions, docker, actions, releasePlease, commitCheck, dependabot, extras);
                    return null;
                });
                UI.section("It writes");
                UI.tree(planned, name);
                UI.section("Then it runs");
                UI.item("svelteInit: the SvelteKit app in frontend/, the IntelliJ run configurations and the frontend as an IntelliJ module");
                if (liveTemplates) UI.item("svelteLiveTemplates --install: the live templates in IntelliJ and WebStorm");
                UI.item("the start page, ESLint and Prettier" + (hexagon != null ? ", a page per feature" : "") + (auth ? ", and the sign in pages" : ""));
                UI.item(manager + " install: the frontend packages");
                UI.item("svelteRun --script=format and svelteSync: formatted sources and the generated frontend files");
                if (generateTs) UI.item("svelteGenerateTs: the TypeScript client in frontend/src/lib/api");
                if (git) UI.item("git init" + (commitCheck ? ", with the commit-msg hook turned on" : ""));
                if (openIdea) UI.item("IntelliJ, with the project open");
            } finally {
                deleteRecursively(preview);
            }
            UI.finishDryRun(name);
            return;
        }

        UI.step("Writing the project files", () -> {
            writeProjectFiles(directory, name, packageName, manager, versions, generateTs, daisy, tailwind, lucide, i18n, locales, strategy,
                auth, database, flyway, flatPackages, hexagon, conventions, docker, actions, releasePlease, commitCheck, dependabot, extras);
            return null;
        });

        gradle(directory, "Creating the SvelteKit app", "svelteInit", "--package-manager=" + manager, "svelteGenerateRunConfigurations");
        if (liveTemplates) gradle(directory, "Installing the live templates", "svelteLiveTemplates", "--install");
        writeFrontendLinting(directory, tailwind || lucide || i18n);
        Files.writeString(directory.resolve("frontend/src/routes/+page.svelte"), startPage(daisy, tailwind, lucide, i18n, auth, generateTs, database, hexagon));
        if (auth) writeAuthPages(directory, daisy, tailwind, i18n);
        if (hexagon != null) writeFeaturePages(directory, hexagon, daisy, tailwind, generateTs, auth, i18n);
        installPackages(directory, manager);
        gradle(directory, "Formatting the frontend", "svelteRun", "--script=format");
        gradle(directory, "Syncing the frontend libraries", "svelteSync");
        if (generateTs) gradle(directory, "Generating the TypeScript client", "svelteGenerateTs");
        if (git) UI.step("Creating the git repository", () -> {
            initGit(directory, commitCheck);
            return null;
        });

        List<String> next = new ArrayList<>();
        next.add("cd " + name);
        if (database) next.add("docker compose up -d");
        next.add((WINDOWS ? "gradlew.bat" : "./gradlew") + " svelteDevAll");
        if (hexagon != null) UI.diagram(moduleDiagram(hexagon, auth));
        UI.done(name, System.nanoTime() - started, next,
            "Then open http://localhost:8080. In IntelliJ, open the folder and run the " + (hexagon != null ? hexagon.starter() + ": Dev" : "Dev") + " configuration.");
        if (openIdea) openInIntellij(idea, directory);
    }

    private void writeProjectFiles(
        Path directory, String name, String packageName, String manager, Versions versions, boolean generateTs, boolean daisy, boolean tailwind,
        boolean lucide, boolean i18n, List<String> locales, String strategy, boolean auth, boolean database, boolean flyway, boolean flatPackages,
        Hexagon hexagon, boolean conventions, boolean docker, boolean actions, boolean releasePlease, boolean commitCheck, boolean dependabot, Extras extras
    ) throws Exception {
        Files.createDirectories(directory);
        writeWrapper(directory, versions);
        Files.writeString(directory.resolve("settings.gradle.kts"), settings(name, conventions, hexagon, auth));
        Files.writeString(directory.resolve("gradle.properties"), "org.gradle.configuration-cache=true\norg.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8\nkotlin.code.style=official\n");
        Files.writeString(directory.resolve(".gitignore"), GITIGNORE);
        Files.writeString(directory.resolve(".editorconfig"), EDITORCONFIG);
        Files.writeString(directory.resolve("gradle/libs.versions.toml"), versionCatalog(versions, auth, database, flyway, flatPackages, conventions, hexagon, extras.exposedTime()));
        if (hexagon == null) {
            Files.writeString(directory.resolve("build.gradle.kts"), buildScript(packageName, auth, database, flyway, flatPackages, conventions, tailwind, daisy, lucide, i18n, locales, strategy, releasePlease, extras.agents())
                .replace("    implementation(libs.exposed.jdbc)\n",
                    extras.exposedTime() ? "    implementation(libs.exposed.jdbc)\n    implementation(libs.exposed.kotlin.datetime)\n" : "    implementation(libs.exposed.jdbc)\n"));
        } else {
            Files.writeString(directory.resolve("build.gradle.kts"), rootHexagonBuild());
        }
        if (conventions) writeBuildLogic(directory, hexagon, packageName, flatPackages);
        if (hexagon != null) {
            HexagonOptions options = new HexagonOptions(generateTs, tailwind, daisy, lucide, i18n, locales, strategy, auth, database, flyway,
                extras.exposedTime(), flatPackages, releasePlease, extras.agents(), extras.railway() != null);
            writeHexagon(directory, name, packageName, hexagon, options);
        }
        Files.writeString(directory.resolve(".env.example"), envExample(name, auth, database));
        if (auth || database) Files.writeString(directory.resolve(".env"), localEnv(name, auth, database));
        Files.writeString(directory.resolve("README.md"), projectReadme(name, auth, database, flyway, flatPackages, conventions, docker, hexagon, releasePlease, commitCheck, dependabot, extras.railway(), extras.exposedTime()));
        if (extras.agents()) {
            AgentGuide guide = new AgentGuide(name, packageName, manager, flatPackages, generateTs, tailwind || lucide || i18n, i18n, auth, database, flyway,
                hexagon, docker, actions, releasePlease, commitCheck, dependabot, extras.railway(), extras.exposedTime());
            writeAgentFiles(directory, guide);
        }
        if (hexagon == null) {
            Path source = flatPackages ? directory.resolve("src/main/kotlin") : directory.resolve("src/main/kotlin").resolve(packageName.replace('.', '/'));
            Files.createDirectories(source);
            Files.writeString(source.resolve("Application.kt"), application(packageName, generateTs, auth, database, extras.railway() != null));
            Files.writeString(source.resolve("Env.kt"), fill(ENV_KT, packageName));
            Files.writeString(source.resolve("Errors.kt"), fill(ERRORS_KT, packageName));
            if (auth) Files.writeString(source.resolve("Auth.kt"), fill(AUTH_KT, packageName));
            if (auth) Files.writeString(source.resolve(database ? "DatabaseUserStore.kt" : "MemoryUserStore.kt"), fill(database ? DATABASE_USER_STORE_KT : MEMORY_USER_STORE_KT, packageName));
            if (database) Files.writeString(source.resolve("Database.kt"), fill(databaseSource(auth, flyway, extras.exposedTime()), packageName));
            Files.createDirectories(directory.resolve("src/main/resources"));
            Files.writeString(directory.resolve("src/main/resources/logback.xml"), LOGBACK);
            if (flyway) writeMigration(directory, auth, null, extras.exposedTime());
        }
        if (i18n) writeMessages(directory, locales);
        if (database) Files.writeString(directory.resolve("compose.yaml"), COMPOSE);
        if (docker) writeDocker(directory, manager, hexagon);
        if (actions) writeWorkflow(directory, manager);
        if (dependabot) writeDependabot(directory, manager, actions, extras.railway() != null);
        if (releasePlease) writeReleasePlease(directory, name, extras.railway());
        if (extras.railway() != null) writeRailway(directory, name, auth, database, extras.railway());
        if (commitCheck) writeCommitHook(directory);
        if (!extras.license().equals("none")) writeLicense(directory, extras.license(), extras.licenseHolder());
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).collect(Collectors.toList())) Files.delete(path);
        }
    }

    private static String fill(String template, String packageName) {
        return template.replace("__PACKAGE__", packageName);
    }

    private String chooseArchitecture() throws IOException {
        if (!flags.containsKey("architecture")) {
            if (flags.containsKey("no-hexagonal") || "false".equals(flags.get("hexagonal"))) flags.put("architecture", "single");
            else if (flags.containsKey("hexagonal")) flags.put("architecture", "features");
        }
        return choose("architecture", "Backend modules", ARCHITECTURES, List.of(
            "single    one module, for small apps",
            "layers    bootstrap, api, app, infrastructure and domain, for mid-sized apps",
            "features  a module per feature, for large apps"), ARCHITECTURES.indexOf("features"));
    }

    private Hexagon askHexagon(boolean auth, boolean layered) throws IOException {
        if (!flags.containsKey("features") && flags.containsKey("contexts")) flags.put("features", flags.get("contexts"));
        String answer = ask("features", "Features, comma separated, or none", "none", FEATURES, "Use lowercase names such as catalog,orders, or none.");
        List<String> names = answer.isEmpty() || answer.equals("none") ? List.of() : Arrays.asList(answer.split(","));
        if (names.stream().distinct().count() != names.size()) throw new SetupException("Each feature needs its own name.");
        for (String feature : names) {
            if (KOTLIN_KEYWORDS.contains(feature)) {
                throw new SetupException("A feature cannot be called " + feature + ", because it is a Kotlin keyword. Pick another name.");
            }
            if ((layered ? RESERVED_LAYER_FEATURES : RESERVED_FEATURES).contains(feature)) {
                throw new SetupException("A feature cannot be called " + feature + (feature.equals("auth") ? ". Sign in is its own feature when you add it." : ". Pick another name."));
            }
        }
        List<Feature> features = new ArrayList<>();
        for (String feature : names) {
            String aggregate = flags.containsKey("aggregate-" + feature)
                ? ask("aggregate-" + feature, "Main aggregate of " + feature, defaultAggregate(feature), AGGREGATE, "Use a class name such as Order.")
                : defaultAggregate(feature);
            if (features.stream().anyMatch(other -> other.aggregate().equals(aggregate))) {
                throw new SetupException("Two features cannot both have an aggregate called " + aggregate + ".");
            }
            if (auth && aggregate.equals("User")) throw new SetupException("The auth feature already has a User. Pick another aggregate for " + feature + ".");
            features.add(new Feature(feature, aggregate));
        }
        return new Hexagon(features, layered);
    }

    private static List<String> moduleDiagram(Hexagon hexagon, boolean auth) {
        if (hexagon.layered()) {
            return List.of(
                "bootstrap -> api -> app -> domain",
                "bootstrap -> infrastructure -> domain");
        }
        List<String> features = new ArrayList<>(featureNames(hexagon, auth));
        String names = features.isEmpty() ? "<feature>" : String.join(", ", features);
        return List.of(
            "app -> features/{" + names + "}/adapters -> application -> domain -> kernel",
            "adapters -> platform -> kernel");
    }

    private Railway askRailway(boolean releasePlease) throws IOException {
        List<String> moments = releasePlease ? List.of("release", "main", "branch") : List.of("main", "release", "branch");
        String recommended = releasePlease ? "release is recommended with release-please" : "release, main or another branch";
        String deployOn = choose("deploy-on", "When should it deploy? (" + recommended + ")", moments);
        String branch = deployOn.equals("branch")
            ? ask("deploy-branch", "Branch that deploys", "production", BRANCH_NAME, "Use a branch name such as production.")
            : null;
        return new Railway(deployOn, branch, releasePlease);
    }

    private static String defaultAggregate(String feature) {
        String singular = feature.length() > 3 && feature.endsWith("s") && !feature.endsWith("ss") ? feature.substring(0, feature.length() - 1) : feature;
        return Character.toUpperCase(singular.charAt(0)) + singular.substring(1);
    }

    private Optional<List<String>> findIntellij() {
        String home = System.getProperty("user.home");
        List<Path> folders = new ArrayList<>();
        String local = System.getenv("LOCALAPPDATA");
        if (local != null) folders.add(Path.of(local, "JetBrains", "Toolbox", "scripts"));
        folders.add(Path.of(home, ".local", "share", "JetBrains", "Toolbox", "scripts"));
        folders.add(Path.of(home, "Library", "Application Support", "JetBrains", "Toolbox", "scripts"));
        String path = System.getenv(WINDOWS ? "Path" : "PATH");
        if (path != null) {
            for (String entry : path.split(java.io.File.pathSeparator)) {
                String folder = entry.trim().replace("\"", "");
                if (!folder.isEmpty()) folders.add(Path.of(folder));
            }
        }
        List<String> names = WINDOWS ? List.of("idea.cmd", "idea.bat", "idea64.exe") : List.of("idea", "idea.sh");
        for (Path folder : folders) {
            for (String name : names) {
                Path launcher = folder.resolve(name);
                if (!Files.isRegularFile(launcher)) continue;
                String file = launcher.toString();
                return Optional.of(WINDOWS && !name.endsWith(".exe") ? List.of("cmd", "/c", file) : List.of(file));
            }
        }
        if (Files.isDirectory(Path.of("/Applications/IntelliJ IDEA.app"))) {
            return Optional.of(List.of("open", "-na", "IntelliJ IDEA", "--args"));
        }
        if (Files.isDirectory(Path.of("/Applications/IntelliJ IDEA CE.app"))) {
            return Optional.of(List.of("open", "-na", "IntelliJ IDEA CE", "--args"));
        }
        return Optional.empty();
    }

    private static void openInIntellij(Optional<List<String>> idea, Path directory) throws IOException {
        if (idea.isEmpty()) {
            UI.note("IntelliJ was not found, so open the folder yourself.");
            return;
        }
        List<String> command = new ArrayList<>(idea.get());
        command.add(directory.toString());
        new ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start();
    }

    private String ask(String flag, String question, String fallback, Pattern valid, String hint) throws IOException {
        if (flags.containsKey(flag)) {
            String value = flags.get(flag);
            if (!valid.matcher(value).matches()) throw new SetupException("--" + flag + "=" + value + " is not valid. " + hint);
            UI.answered(question, value, 0);
            return value;
        }
        if (acceptDefaults) {
            UI.answered(question, fallback, 0);
            return fallback;
        }
        int lines = 0;
        while (true) {
            String answer = prompt(UI.question(question, fallback));
            lines++;
            String value = answer.isEmpty() ? fallback : answer;
            if (valid.matcher(value).matches()) {
                UI.answered(question, value, lines);
                return value;
            }
            UI.hint(hint);
            lines++;
        }
    }

    private String choose(String flag, String question, List<String> options) throws IOException {
        return choose(flag, question, options, options, 0);
    }

    private String choose(String flag, String question, List<String> options, List<String> labels, int fallback) throws IOException {
        if (flags.containsKey(flag)) {
            String value = flags.get(flag);
            if (!options.contains(value)) throw new SetupException("--" + flag + " must be one of " + options + ".");
            UI.answered(question, value, 0);
            return value;
        }
        if (acceptDefaults || options.size() == 1) {
            UI.answered(question, options.get(fallback), 0);
            return options.get(fallback);
        }
        if (KEYS.available()) {
            String picked = options.get(labels.indexOf(UI.menu(question, labels, KEYS, fallback)));
            UI.answered(question, picked, options.size() + 1);
            return picked;
        }
        UI.choices(question, labels, fallback);
        int lines = options.size() + 1;
        while (true) {
            String answer = prompt(UI.question("Choose a number", String.valueOf(fallback + 1)));
            lines++;
            String value = null;
            if (answer.isEmpty()) value = options.get(fallback);
            else if (options.contains(answer)) value = answer;
            else {
                try {
                    value = options.get(Integer.parseInt(answer) - 1);
                } catch (NumberFormatException | IndexOutOfBoundsException failure) {
                    UI.hint("Enter a number from 1 to " + options.size() + ".");
                    lines++;
                }
            }
            if (value != null) {
                UI.answered(question, value, lines);
                return value;
            }
        }
    }

    private boolean confirm(String flag, String question, boolean fallback) throws IOException {
        Boolean preset = null;
        if (flags.containsKey(flag)) preset = !flags.get(flag).equals("false");
        else if (flags.containsKey("no-" + flag)) preset = false;
        else if (acceptDefaults) preset = fallback;
        if (preset != null) {
            UI.answered(question, preset ? "Yes" : "No", 0);
            return preset;
        }
        if (KEYS.available()) {
            boolean picked = UI.toggle(question, fallback, KEYS);
            UI.answered(question, picked ? "Yes" : "No", 1);
            return picked;
        }
        int lines = 0;
        while (true) {
            String answer = prompt(UI.question(question, fallback ? "Y/n" : "y/N")).toLowerCase(Locale.ROOT);
            lines++;
            Boolean value = null;
            if (answer.isEmpty()) value = fallback;
            else if (answer.equals("y") || answer.equals("yes")) value = true;
            else if (answer.equals("n") || answer.equals("no")) value = false;
            if (value != null) {
                UI.answered(question, value ? "Yes" : "No", lines);
                return value;
            }
            UI.hint("Answer y or n.");
            lines++;
        }
    }

    private String prompt(String text) throws IOException {
        System.out.print(text);
        System.out.flush();
        String line = input.readLine();
        if (line == null) throw new SetupException("Input ended before all questions were answered. Add --yes to accept the defaults.");
        return line.trim();
    }

    private Versions resolveVersions() throws Exception {
        if ("main".equals(flags.get("version")) && !flags.containsKey("local-build")) return mainSnapshot();
        String local = flags.get("local-build");
        if (local != null) {
            Path root = Path.of(local).toAbsolutePath();
            Versions versions = parseVersions("0.0.0", Files.readString(root.resolve("gradle/libs.versions.toml")));
            versions.localBuild = root;
            return versions;
        }
        String release = flags.containsKey("version") ? flags.get("version") : latestRelease();
        return parseVersions(release, download(REPOSITORY + "/v" + release + "/gradle/libs.versions.toml"));
    }

    private Versions mainSnapshot() throws Exception {
        if (!isOnPath("git")) throw new SetupException("--version=main needs git to fetch the main branch.");
        Path checkout = Path.of(System.getProperty("user.home"), ".ktor-svelte", "main");
        if (Files.isDirectory(checkout.resolve(".git"))) {
            run(checkout, "git", "fetch", "--depth", "1", "origin", "main");
            run(checkout, "git", "reset", "--hard", "FETCH_HEAD");
        } else {
            Files.createDirectories(checkout.getParent());
            run(checkout.getParent(), "git", "clone", "--depth", "1", "--branch", "main", GIT_REPOSITORY, checkout.toString());
        }
        Path wrapper = checkout.resolve(WINDOWS ? "gradlew.bat" : "gradlew");
        checkout.resolve("gradlew").toFile().setExecutable(true);
        UI.note("Publishing the main branch to your local Maven repository as " + MAIN_SNAPSHOT);
        run(checkout, wrapper.toString(), "publishToMavenLocal", "-PreleaseVersion=" + MAIN_SNAPSHOT, "--console=plain", "-q");
        Versions versions = parseVersions(MAIN_SNAPSHOT, Files.readString(checkout.resolve("gradle/libs.versions.toml")));
        versions.wrapperSource = checkout;
        versions.mavenLocal = true;
        return versions;
    }

    private static void run(Path directory, String... command) throws Exception {
        Process process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        if (process.waitFor() != 0) throw new SetupException(String.join(" ", command) + " failed in " + directory + ":\n" + output);
    }

    private Optional<String> newerRelease(String release) {
        if (!flags.containsKey("version") || flags.containsKey("local-build") || MAIN.equals(flags.get("version"))) return Optional.empty();
        try {
            String latest = latestRelease();
            return compareVersions(latest, release) > 0 ? Optional.of(latest) : Optional.empty();
        } catch (Exception unreachable) {
            return Optional.empty();
        }
    }

    static int compareVersions(String left, String right) {
        String[] leftParts = left.split("[.-]");
        String[] rightParts = right.split("[.-]");
        for (int index = 0; index < Math.max(leftParts.length, rightParts.length); index++) {
            String leftPart = index < leftParts.length ? leftParts[index] : "0";
            String rightPart = index < rightParts.length ? rightParts[index] : "0";
            boolean leftNumber = leftPart.chars().allMatch(Character::isDigit);
            boolean rightNumber = rightPart.chars().allMatch(Character::isDigit);
            int result = leftNumber && rightNumber
                ? Long.compare(Long.parseLong(leftPart), Long.parseLong(rightPart))
                : leftNumber != rightNumber ? (leftNumber ? 1 : -1) : leftPart.compareTo(rightPart);
            if (result != 0) return result;
        }
        return 0;
    }

    private String latestRelease() throws Exception {
        String metadata = download(METADATA);
        int start = metadata.indexOf("<release>");
        int end = metadata.indexOf("</release>");
        if (start < 0 || end < 0) throw new SetupException("Could not read the latest version from Maven Central.");
        return metadata.substring(start + "<release>".length(), end).trim();
    }

    private static Versions parseVersions(String release, String catalog) {
        Versions versions = new Versions();
        versions.release = release;
        versions.kotlin = catalogVersion(catalog, "kotlin");
        versions.ktor = catalogVersion(catalog, "ktor");
        versions.logback = catalogVersion(catalog, "logback");
        versions.ktlint = catalogVersion(catalog, "ktlint");
        versions.exposed = catalogVersion(catalog, "exposed");
        versions.hikari = catalogVersion(catalog, "hikari");
        versions.postgresql = catalogVersion(catalog, "postgresql");
        versions.flyway = catalogVersion(catalog, "flyway");
        versions.ideaExt = catalogVersion(catalog, "ideaExt");
        versions.junit = catalogVersion(catalog, "junit");
        versions.coroutines = catalog
            .lines()
            .filter(line -> line.startsWith("kotlinxCoroutines = "))
            .findFirst()
            .map(line -> line.substring(line.indexOf('"') + 1, line.lastIndexOf('"')))
            .orElse(COROUTINES_FALLBACK);
        return versions;
    }

    private static String catalogVersion(String catalog, String key) {
        return catalog
            .lines()
            .filter(line -> line.startsWith(key + " = "))
            .findFirst()
            .map(line -> line.substring(line.indexOf('"') + 1, line.lastIndexOf('"')))
            .orElseThrow(() -> new SetupException("The release has no " + key + " version."));
    }

    private void writeWrapper(Path directory, Versions versions) throws Exception {
        Files.createDirectories(directory.resolve("gradle/wrapper"));
        for (String file : List.of("gradlew", "gradlew.bat", "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties")) {
            Path target = directory.resolve(file);
            Path source = versions.localBuild != null ? versions.localBuild : versions.wrapperSource;
            if (source != null) {
                Files.copy(source.resolve(file), target, StandardCopyOption.REPLACE_EXISTING);
            } else {
                HttpResponse<InputStream> response = get(REPOSITORY + "/v" + versions.release + "/" + file);
                try (InputStream body = response.body()) {
                    Files.copy(body, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        directory.resolve("gradlew").toFile().setExecutable(true);
    }

    private String settings(String name, boolean conventions, Hexagon hexagon, boolean auth) {
        String base = baseSettings(name, conventions);
        if (hexagon == null) return base;
        StringBuilder text = new StringBuilder(base).append("\nenableFeaturePreview(\"TYPESAFE_PROJECT_ACCESSORS\")\n\n");
        if (hexagon.layered()) {
            text.append("include(").append(LAYER_MODULES.stream().map(module -> "\":" + module + "\"").collect(Collectors.joining(", "))).append(")\n");
            return text.toString();
        }
        text.append("include(\":app\", \":kernel\", \":platform\")\n");
        for (String feature : featureNames(hexagon, auth)) {
            String path = "\":features:" + feature + ":";
            text.append("include(").append(path).append("domain\", ").append(path).append("application\", ").append(path).append("adapters\")\n");
        }
        return text.toString();
    }

    private String baseSettings(String name, boolean conventions) {
        String local = flags.get("local-build");
        String gradlePath = local == null ? null : Path.of(local).toAbsolutePath().toString().replace('\\', '/');
        StringBuilder text = new StringBuilder("pluginManagement {\n");
        if (conventions) text.append("    includeBuild(\"build-logic\")\n");
        if (gradlePath != null) text.append("    includeBuild(\"").append(gradlePath).append("\")\n");
        String snapshots = MAIN.equals(flags.get("version")) && local == null ? "        mavenLocal()\n" : "";
        text.append("    repositories {\n").append(snapshots).append("        gradlePluginPortal()\n        mavenCentral()\n    }\n}\n\n");
        text.append("dependencyResolutionManagement {\n    repositories {\n").append(snapshots).append("        mavenCentral()\n    }\n}\n\n");
        text.append("rootProject.name = \"").append(name).append("\"\n");
        if (gradlePath != null) text.append("\nincludeBuild(\"").append(gradlePath).append("\")\n");
        return text.toString();
    }

    private static void writeHexagon(
        Path directory, String name, String packageName, Hexagon hexagon, HexagonOptions options) throws IOException {
        boolean flat = options.flatPackages();
        boolean layered = hexagon.layered();
        Set<String> flags = hexagonFlags(options, layered);
        Map<String, String> shared = sharedNames(packageName, layered);
        String kernelPackage = shared.get("__KERNEL__");
        Path kernel = directory.resolve(layered ? "domain" : "kernel");
        if (layered) writeLayerBuilds(directory, options);
        else writeModuleBuild(kernel, false, List.of());
        Path kernelSource = folder(kernel, kernelPackage, "", flat, false);
        writeTemplate(kernelSource.resolve("DomainException.kt"), kernelPackage, DOMAIN_EXCEPTION_KT, shared, flags);
        if (options.auth()) writeTemplate(kernelSource.resolve("UserId.kt"), kernelPackage, KERNEL_USER_ID_KT, shared, flags);
        if (layered) writeLayerPlumbing(directory, packageName, options, flags);
        else writePlatform(directory.resolve("platform"), packageName, options, flags);
        for (Feature feature : hexagon.features()) writeFeature(directory, packageName, feature, layered, options, flags);
        if (options.auth()) writeAuthFeature(directory, packageName, layered, options, flags);
        Path starter = directory.resolve(hexagon.starter());
        Files.createDirectories(starter);
        Files.writeString(starter.resolve("build.gradle.kts"), appBuildScript(name, packageName, hexagon, options));
        Path starterSource = folder(starter, packageName, "", flat, false);
        Files.writeString(starterSource.resolve("Application.kt"), hexagonApplication(packageName, hexagon, options));
        Files.writeString(starterSource.resolve("Wiring.kt"), wiring(packageName, hexagon, options));
        if (layered) {
            Files.writeString(starterSource.resolve("Env.kt"), kotlinFile(packageName, List.of("java.io.File"), PLATFORM_ENV_KT));
            writeTemplate(starterSource.resolve("Settings.kt"), packageName, PLATFORM_SETTINGS_KT, shared, flags);
        }
        Path starterTest = folder(starter, packageName, "", flat, true);
        Optional<Feature> first = hexagon.first();
        if (first.isPresent()) {
            writeTemplate(starterTest.resolve("ApplicationTest.kt"), packageName, APPLICATION_TEST_KT, featureNames(packageName, first.get(), layered), flags);
        } else {
            writeTemplate(starterTest.resolve("ApplicationTest.kt"), packageName, EMPTY_APPLICATION_TEST_KT, shared, flags);
        }
        Files.writeString(starterTest.resolve("ArchitectureTest.kt"), fill(layered ? LAYERS_ARCHITECTURE_TEST_KT : ARCHITECTURE_TEST_KT, packageName));
        Files.createDirectories(starter.resolve("src/main/resources"));
        Files.writeString(starter.resolve("src/main/resources/logback.xml"), LOGBACK);
        if (options.flyway()) writeMigration(starter, options.auth(), hexagon, options.exposedTime());
    }

    private static Set<String> hexagonFlags(HexagonOptions options, boolean layered) {
        Set<String> flags = new HashSet<>();
        flags.add(options.auth() ? "OWNED" : "SHARED");
        flags.add(options.database() ? "DB" : "NODB");
        flags.add(layered ? "LAYERS" : "FEATURES");
        if (options.auth()) flags.add("AUTH");
        if (options.flyway()) flags.add("FLYWAY");
        else flags.add("SCHEMA");
        return flags;
    }

    private static void writeLayerBuilds(Path directory, HexagonOptions options) throws IOException {
        writeModuleBuild(directory.resolve("domain"), false, List.of());
        writeModuleBuild(directory.resolve("app"), false, List.of(
            "api(projects.domain)",
            "testImplementation(projects.infrastructure)",
            "testImplementation(libs.kotlinx.coroutines.core)"));
        List<String> api = new ArrayList<>(List.of(
            "api(projects.app)",
            "api(libs.ktor.server.core)",
            "api(libs.ktor.svelte.server)",
            "implementation(libs.ktor.server.status.pages)"));
        if (options.auth()) {
            api.add("api(libs.ktor.server.auth)");
            api.add("api(libs.ktor.server.sessions)");
        }
        writeModuleBuild(directory.resolve("api"), true, api);
        List<String> infrastructure = new ArrayList<>(List.of("api(projects.domain)", "implementation(libs.kotlinx.coroutines.core)"));
        if (options.database()) {
            infrastructure.add("api(libs.ktor.server.core)");
            infrastructure.add("api(libs.exposed.jdbc)");
            if (options.exposedTime()) infrastructure.add("api(libs.exposed.kotlin.datetime)");
            infrastructure.add("implementation(libs.hikari)");
            infrastructure.add("runtimeOnly(libs.postgresql)");
        }
        if (options.flyway()) {
            infrastructure.add("implementation(libs.flyway.core)");
            infrastructure.add("runtimeOnly(libs.flyway.postgresql)");
        }
        if (options.database()) {
            infrastructure.add("testImplementation(libs.testcontainers.postgresql)");
            infrastructure.add("testImplementation(libs.testcontainers.junit.jupiter)");
        }
        writeModuleBuild(directory.resolve("infrastructure"), false, infrastructure);
    }

    private static void writeLayerPlumbing(Path directory, String packageName, HexagonOptions options, Set<String> flags) throws IOException {
        Map<String, String> shared = sharedNames(packageName, true);
        String apiPackage = packageName + ".api";
        Path api = folder(directory.resolve("api"), apiPackage, "", options.flatPackages(), false);
        writeTemplate(api.resolve("Errors.kt"), apiPackage, PLATFORM_ERRORS_KT, shared, flags);
        if (options.auth()) writeTemplate(api.resolve("Sessions.kt"), apiPackage, PLATFORM_SESSIONS_KT, shared, flags);
        String infrastructurePackage = packageName + ".infrastructure";
        Path infrastructure = folder(directory.resolve("infrastructure"), infrastructurePackage, "", options.flatPackages(), false);
        if (options.database()) writeTemplate(infrastructure.resolve("Database.kt"), infrastructurePackage, PLATFORM_DATABASE_KT, shared, flags);
    }

    private static void writePlatform(Path module, String packageName, HexagonOptions options, Set<String> flags) throws IOException {
        List<String> dependencies = new ArrayList<>(List.of(
            "api(projects.kernel)",
            "api(libs.ktor.server.core)",
            "api(libs.ktor.svelte.server)",
            "implementation(libs.ktor.server.status.pages)"));
        if (options.auth()) {
            dependencies.add("api(libs.ktor.server.auth)");
            dependencies.add("api(libs.ktor.server.sessions)");
        }
        if (options.database()) {
            dependencies.add("api(libs.exposed.jdbc)");
            if (options.exposedTime()) dependencies.add("api(libs.exposed.kotlin.datetime)");
            dependencies.add("implementation(libs.hikari)");
            dependencies.add("runtimeOnly(libs.postgresql)");
        }
        if (options.flyway()) {
            dependencies.add("implementation(libs.flyway.core)");
            dependencies.add("runtimeOnly(libs.flyway.postgresql)");
        }
        writeModuleBuild(module, false, dependencies);
        String platformPackage = packageName + ".platform";
        Map<String, String> names = sharedNames(packageName, false);
        Path source = folder(module, platformPackage, "", options.flatPackages(), false);
        Files.writeString(source.resolve("Env.kt"), kotlinFile(platformPackage, List.of("java.io.File"), PLATFORM_ENV_KT));
        writeTemplate(source.resolve("Settings.kt"), platformPackage, PLATFORM_SETTINGS_KT, names, flags);
        writeTemplate(source.resolve("Errors.kt"), platformPackage, PLATFORM_ERRORS_KT, names, flags);
        if (options.database()) writeTemplate(source.resolve("Database.kt"), platformPackage, PLATFORM_DATABASE_KT, names, flags);
        if (options.auth()) writeTemplate(source.resolve("Sessions.kt"), platformPackage, PLATFORM_SESSIONS_KT, names, flags);
    }

    private static Map<String, String> sharedNames(String packageName, boolean layered) {
        Map<String, String> names = new HashMap<>();
        names.put("__KERNEL__", packageName + (layered ? ".domain" : ".kernel"));
        names.put("__PLATFORM__", packageName + (layered ? ".api" : ".platform"));
        names.put("__DATABASE__", packageName + (layered ? ".infrastructure" : ".platform"));
        return names;
    }

    private static Map<String, String> packages(String packageName, String feature, boolean layered) {
        Map<String, String> names = sharedNames(packageName, layered);
        if (layered) {
            names.put("__DOMAIN__", packageName + ".domain." + feature);
            names.put("__PORTS__", packageName + ".domain." + feature);
            names.put("__APPLICATION__", packageName + ".app." + feature);
            names.put("__WEB__", packageName + ".api." + feature);
            names.put("__PERSISTENCE__", packageName + ".infrastructure." + feature);
            names.put("__SECURITY__", packageName + ".infrastructure." + feature);
        } else {
            String base = packageName + "." + feature;
            names.put("__DOMAIN__", base + ".domain");
            names.put("__PORTS__", base + ".application");
            names.put("__APPLICATION__", base + ".application");
            names.put("__WEB__", base + ".adapters.web");
            names.put("__PERSISTENCE__", base + ".adapters.persistence");
            names.put("__SECURITY__", base + ".adapters.security");
        }
        return names;
    }

    private static Map<String, String> featureNames(String packageName, Feature feature, boolean layered) {
        String aggregate = feature.aggregate();
        String port = plural(aggregate);
        String human = aggregate.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        Map<String, String> names = packages(packageName, feature.name(), layered);
        names.put("__AGGREGATE__", aggregate);
        names.put("__VARIABLE__", decapitalize(aggregate));
        names.put("__PORT__", port);
        names.put("__PORT_VARIABLE__", decapitalize(port));
        names.put("__FEATURE__", feature.name());
        names.put("__TABLE__", tableName(feature));
        names.put("__HUMAN__", human);
        String article = "aeiou".indexOf(human.charAt(0)) >= 0 ? "an" : "a";
        names.put("__ARTICLE__", Character.toUpperCase(article.charAt(0)) + article.substring(1));
        names.put("__ARTICLE_LOWER__", article);
        names.put("__HUMAN_PLURAL__", plural(aggregate).replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT));
        return names;
    }

    private record FeatureFiles(Path directory, String packageName, String feature, boolean layered, boolean flat, Map<String, String> names, Set<String> flags) {
        void main(String key, String file, String template) throws IOException {
            write(key, file, template, false);
        }

        void test(String key, String file, String template) throws IOException {
            write(key, file, template, true);
        }

        private void write(String key, String file, String template, boolean test) throws IOException {
            String module = layered
                ? switch (key) {
                    case "__DOMAIN__", "__PORTS__" -> "domain";
                    case "__APPLICATION__" -> "app";
                    case "__WEB__" -> "api";
                    default -> "infrastructure";
                }
                : switch (key) {
                    case "__DOMAIN__" -> "domain";
                    case "__APPLICATION__", "__PORTS__" -> "application";
                    default -> "adapters";
                };
            Path moduleDirectory = layered ? directory.resolve(module) : directory.resolve("features").resolve(feature).resolve(module);
            String modulePackage = packageName + "." + (layered ? module : feature + "." + module);
            String filePackage = names.get(key);
            String subPackage = filePackage.equals(modulePackage) ? "" : filePackage.substring(modulePackage.length() + 1);
            writeTemplate(folder(moduleDirectory, modulePackage, subPackage, flat, test).resolve(file), filePackage, template, names, flags);
        }
    }

    private static void writeFeature(
        Path directory, String packageName, Feature feature, boolean layered, HexagonOptions options, Set<String> flags) throws IOException {
        if (!layered) writeLayerModules(directory.resolve("features").resolve(feature.name()), feature.name(), options.database());
        String aggregate = feature.aggregate();
        String port = plural(aggregate);
        FeatureFiles files = new FeatureFiles(directory, packageName, feature.name(), layered, options.flatPackages(), featureNames(packageName, feature, layered), flags);
        files.main("__DOMAIN__", aggregate + ".kt", FEATURE_DOMAIN_KT);
        files.main("__PORTS__", port + ".kt", FEATURE_PORT_KT);
        files.main("__APPLICATION__", "Create" + aggregate + ".kt", FEATURE_CREATE_KT);
        files.main("__APPLICATION__", "List" + port + ".kt", FEATURE_LIST_KT);
        files.main("__WEB__", aggregate + "Routes.kt", FEATURE_ROUTES_KT);
        files.main("__PERSISTENCE__", "InMemory" + port + ".kt", FEATURE_MEMORY_KT);
        if (options.database()) files.main("__PERSISTENCE__", "Exposed" + port + ".kt", FEATURE_EXPOSED_KT);
        files.test("__APPLICATION__", "Create" + aggregate + "Test.kt", FEATURE_TEST_KT);
        files.test("__PERSISTENCE__", port + "Contract.kt", FEATURE_CONTRACT_KT);
        files.test("__PERSISTENCE__", "InMemory" + port + "Test.kt", FEATURE_MEMORY_TEST_KT);
        if (options.database()) files.test("__PERSISTENCE__", "Exposed" + port + "Test.kt", FEATURE_EXPOSED_TEST_KT);
    }

    private static void writeAuthFeature(Path directory, String packageName, boolean layered, HexagonOptions options, Set<String> flags) throws IOException {
        if (!layered) writeLayerModules(directory.resolve("features/auth"), "auth", options.database());
        FeatureFiles files = new FeatureFiles(directory, packageName, "auth", layered, options.flatPackages(), packages(packageName, "auth", layered), flags);
        files.main("__DOMAIN__", "User.kt", AUTH_USER_KT);
        files.main("__PORTS__", "Users.kt", AUTH_USERS_KT);
        files.main("__PORTS__", "PasswordHasher.kt", AUTH_PASSWORD_HASHER_KT);
        files.main("__APPLICATION__", "RegisterUser.kt", AUTH_REGISTER_KT);
        files.main("__APPLICATION__", "SignIn.kt", AUTH_SIGN_IN_KT);
        files.main("__WEB__", "AuthRoutes.kt", AUTH_ROUTES_KT);
        files.main("__SECURITY__", "Pbkdf2PasswordHasher.kt", AUTH_PBKDF2_KT);
        files.main("__PERSISTENCE__", "InMemoryUsers.kt", AUTH_MEMORY_USERS_KT);
        if (options.database()) files.main("__PERSISTENCE__", "ExposedUsers.kt", AUTH_EXPOSED_USERS_KT);
        files.test("__APPLICATION__", "SignInTest.kt", AUTH_TEST_KT);
        files.test("__PERSISTENCE__", "UsersContract.kt", AUTH_USERS_CONTRACT_KT);
        files.test("__PERSISTENCE__", "InMemoryUsersTest.kt", AUTH_MEMORY_USERS_TEST_KT);
        if (options.database()) files.test("__PERSISTENCE__", "ExposedUsersTest.kt", AUTH_EXPOSED_USERS_TEST_KT);
    }

    private static void writeLayerModules(Path feature, String name, boolean database) throws IOException {
        String accessor = "projects.features." + accessor(name);
        writeModuleBuild(feature.resolve("domain"), false, List.of("api(projects.kernel)"));
        writeModuleBuild(feature.resolve("application"), false, List.of("api(" + accessor + ".domain)", "testImplementation(" + accessor + ".adapters)"));
        List<String> adapters = new ArrayList<>(List.of("api(" + accessor + ".application)", "api(projects.platform)"));
        if (database) {
            adapters.add("testImplementation(libs.testcontainers.postgresql)");
            adapters.add("testImplementation(libs.testcontainers.junit.jupiter)");
        }
        writeModuleBuild(feature.resolve("adapters"), true, adapters);
    }

    private static final Pattern CONDITION = Pattern.compile(" *__IF_([A-Z]+)__");

    private static void writeTemplate(Path file, String packageName, String template, Map<String, String> names, Set<String> flags) throws IOException {
        List<String> kept = new ArrayList<>();
        for (String line : template.lines().collect(Collectors.toList())) {
            java.util.regex.Matcher matcher = CONDITION.matcher(line);
            boolean keep = true;
            while (matcher.find()) keep &= flags.contains(matcher.group(1));
            if (keep) kept.add(CONDITION.matcher(line).replaceAll(""));
        }
        String text = String.join("\n", kept);
        for (Map.Entry<String, String> name : names.entrySet().stream().sorted((left, right) -> right.getKey().length() - left.getKey().length()).collect(Collectors.toList())) {
            text = text.replace(name.getKey(), name.getValue());
        }
        List<String> lines = text.lines().collect(Collectors.toList());
        List<String> imports = lines.stream().takeWhile(line -> line.startsWith("import ")).map(line -> line.substring("import ".length())).collect(Collectors.toList());
        String body = String.join("\n", lines.subList(imports.size(), lines.size())).replaceFirst("^\n+", "") + "\n";
        Files.writeString(file, kotlinFile(packageName, imports, body));
    }

    private static Path folder(Path module, String modulePackage, String subPackage, boolean flat, boolean test) throws IOException {
        Path root = module.resolve(test ? "src/test/kotlin" : "src/main/kotlin");
        String relative = flat ? subPackage : subPackage.isEmpty() ? modulePackage : modulePackage + "." + subPackage;
        Path folder = relative.isEmpty() ? root : root.resolve(relative.replace('.', '/'));
        Files.createDirectories(folder);
        return folder;
    }

    private static String plural(String word) {
        if (word.matches(".*[^aeiouAEIOU]y")) return word.substring(0, word.length() - 1) + "ies";
        if (word.matches(".*(s|x|z|ch|sh)")) return word + "es";
        return word + "s";
    }

    private static String decapitalize(String word) {
        return Character.toLowerCase(word.charAt(0)) + word.substring(1);
    }

    private static String tableName(Feature feature) {
        return feature.name() + "_" + feature.aggregate().replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    private static String accessor(String projectName) {
        StringBuilder text = new StringBuilder();
        boolean upper = false;
        for (char character : projectName.toCharArray()) {
            if (character == '-') {
                upper = true;
            } else {
                text.append(upper ? Character.toUpperCase(character) : character);
                upper = false;
            }
        }
        return text.toString();
    }

    private static List<String> featureNames(Hexagon hexagon, boolean auth) {
        List<String> names = hexagon.features().stream().map(Feature::name).collect(Collectors.toList());
        if (auth) names.add("auth");
        return names;
    }

    private static String rootHexagonBuild() {
        return "plugins {\n"
            + "    id(\"kotlin-conventions\") apply false\n"
            + "    alias(libs.plugins.ktor) apply false\n"
            + "    alias(libs.plugins.ktor.svelte) apply false\n"
            + "}\n";
    }

    private static String appBuildScript(String name, String packageName, Hexagon hexagon, HexagonOptions options) {
        StringBuilder imports = new StringBuilder();
        if (options.daisy()) imports.append("import io.github.nijasc.ktor.svelte.gradle.DaisyTheme\n");
        if (options.i18n()) imports.append("import io.github.nijasc.ktor.svelte.gradle.LocaleStrategy\n");
        if (imports.length() > 0) imports.append("\n");
        StringBuilder svelte = new StringBuilder("    frontendDir = layout.projectDirectory.dir(\"../frontend\")\n");
        if (!options.agents()) svelte.append("    agentsGuide = false\n");
        String libraries = svelteLibraries(options.tailwind(), options.daisy(), options.lucide(), options.i18n(), options.locales(), options.strategy());
        if (!libraries.isEmpty()) svelte.append("    libraries {\n").append(libraries).append("    }\n");
        if (options.flyway()) svelte.append("    utils {\n        flyway()\n    }\n");
        StringBuilder dependencies = new StringBuilder();
        if (hexagon.layered()) {
            dependencies.append("    implementation(projects.api)\n    implementation(projects.infrastructure)\n");
        } else {
            dependencies.append("    implementation(projects.platform)\n");
            featureNames(hexagon, options.auth()).forEach(feature -> dependencies.append("    implementation(projects.features.").append(accessor(feature)).append(".adapters)\n"));
        }
        dependencies.append("    implementation(libs.ktor.server.netty)\n    implementation(libs.logback)\n");
        dependencies.append("    testImplementation(libs.ktor.server.test.host)\n    testImplementation(libs.konsist)\n");
        return imports
            + "plugins {\n"
            + "    id(\"kotlin-conventions\")\n"
            + "    id(\"io.ktor.plugin\")\n"
            + "    application\n"
            + "    id(\"io.github.nijasc.ktor-svelte\")\n"
            + "}\n\n"
            + "group = \"" + packageName + "\"\n"
            + (options.releasePlease() ? "version = rootProject.file(\"version.txt\").readText().trim()\n\n" : "version = \"0.1.0\"\n\n")
            + "application {\n    mainClass = \"" + packageName + ".ApplicationKt\"\n}\n\n"
            + "ktor {\n"
            + "    openApi {\n        enabled = true\n        codeInferenceEnabled = true\n        onlyCommented = false\n    }\n"
            + "    fatJar {\n        archiveFileName = \"" + name + "-all.jar\"\n    }\n"
            + "}\n\n"
            + "tasks.named<JavaExec>(\"run\") {\n    workingDir = rootDir\n}\n\n"
            + (options.flyway() ? "tasks.shadowJar {\n    mergeServiceFiles()\n}\n\n" : "")
            + "svelte {\n" + svelte + "}\n\n"
            + "dependencies {\n" + dependencies + "}\n";
    }

    private static String hexagonApplication(String packageName, Hexagon hexagon, HexagonOptions options) {
        boolean layered = hexagon.layered();
        Map<String, String> shared = sharedNames(packageName, layered);
        String platform = shared.get("__PLATFORM__");
        List<String> imports = new ArrayList<>(List.of(
            "io.github.nijasc.ktor.svelte.Svelte",
            "io.ktor.server.application.Application",
            "io.ktor.server.application.install",
            "io.ktor.server.engine.embeddedServer",
            "io.ktor.server.netty.Netty",
            (layered ? packageName : platform) + ".Settings",
            platform + ".configureErrors"));
        List<String> tables = new ArrayList<>();
        StringBuilder routes = new StringBuilder();
        for (Feature feature : hexagon.features()) {
            Map<String, String> names = packages(packageName, feature.name(), layered);
            String port = plural(feature.aggregate());
            imports.add(names.get("__WEB__") + "." + feature.name() + "Routes");
            routes.append("        ").append(feature.name()).append("Routes(wiring.create").append(feature.aggregate())
                .append(", wiring.list").append(port).append(")\n");
            if (options.database() && !options.flyway()) {
                imports.add(names.get("__PERSISTENCE__") + "." + feature.aggregate() + "Table");
                tables.add(feature.aggregate() + "Table");
            }
        }
        if (options.auth()) {
            Map<String, String> names = packages(packageName, "auth", layered);
            imports.add(names.get("__WEB__") + ".authRoutes");
            imports.add(platform + ".SessionSettings");
            imports.add(platform + ".configureSessions");
            routes.append("        authRoutes(wiring.registerUser, wiring.signIn)\n");
            if (options.database() && !options.flyway()) {
                imports.add(names.get("__PERSISTENCE__") + ".UserTable");
                tables.add("UserTable");
            }
        }
        imports.add("io.ktor.server.routing.routing");
        if (options.database()) imports.add(shared.get("__DATABASE__") + ".configureDatabase");
        String database = options.database()
            ? "    configureDatabase(settings.database" + tables.stream().map(table -> ", " + table).collect(Collectors.joining()) + ")\n"
            : "";
        String wiring = options.database() ? "Wiring.exposed()" : "Wiring.inMemory()";
        String appCall = options.auth() ? "    app(" + wiring + ", settings.session)\n" : "    app(" + wiring + ")\n";
        String appSignature = options.auth()
            ? "fun Application.app(\n    wiring: Wiring,\n    session: SessionSettings,\n) {\n"
            : "fun Application.app(wiring: Wiring) {\n";
        return kotlinFile(packageName, imports, "")
            + "fun main() {\n"
            + "    val settings = Settings.fromEnvironment()\n"
            + "    embeddedServer(Netty, port = settings.port) { module(settings) }.start(wait = true)\n"
            + "}\n\n"
            + "fun Application.module(settings: Settings) {\n"
            + database
            + appCall
            + "}\n\n"
            + appSignature
            + "    install(Svelte) {\n"
            + (options.generateTs() ? "        generateTs = true\n" : "")
            + (options.healthEndpoint() ? "        healthEndpoint = true\n" : "")
            + "        transport {\n            json()\n            compression()\n        }\n"
            + "    }\n"
            + "    configureErrors()\n"
            + (options.auth() ? "    configureSessions(session)\n" : "")
            + "\n    routing {\n" + routes + "    }\n"
            + "}\n";
    }

    private static String wiring(String packageName, Hexagon hexagon, HexagonOptions options) {
        boolean layered = hexagon.layered();
        List<String> imports = new ArrayList<>();
        List<String> parameters = new ArrayList<>();
        List<String> useCases = new ArrayList<>();
        List<String> memory = new ArrayList<>();
        List<String> exposed = new ArrayList<>();
        for (Feature feature : hexagon.features()) {
            Map<String, String> names = packages(packageName, feature.name(), layered);
            String aggregate = feature.aggregate();
            String port = plural(aggregate);
            String variable = decapitalize(port);
            imports.add(names.get("__PORTS__") + "." + port);
            imports.add(names.get("__APPLICATION__") + ".Create" + aggregate);
            imports.add(names.get("__APPLICATION__") + ".List" + port);
            imports.add(names.get("__PERSISTENCE__") + ".InMemory" + port);
            if (options.database()) imports.add(names.get("__PERSISTENCE__") + ".Exposed" + port);
            parameters.add(variable + ": " + port);
            useCases.add("val create" + aggregate + " = Create" + aggregate + "(" + variable + ")");
            useCases.add("val list" + port + " = List" + port + "(" + variable + ")");
            memory.add("InMemory" + port + "()");
            exposed.add("Exposed" + port + "()");
        }
        if (options.auth()) {
            Map<String, String> names = packages(packageName, "auth", layered);
            imports.addAll(List.of(
                names.get("__PORTS__") + ".PasswordHasher",
                names.get("__APPLICATION__") + ".RegisterUser",
                names.get("__APPLICATION__") + ".SignIn",
                names.get("__PORTS__") + ".Users",
                names.get("__PERSISTENCE__") + ".InMemoryUsers",
                names.get("__SECURITY__") + ".Pbkdf2PasswordHasher"));
            if (options.database()) imports.add(names.get("__PERSISTENCE__") + ".ExposedUsers");
            parameters.add("users: Users");
            parameters.add("passwords: PasswordHasher");
            useCases.add("val registerUser = RegisterUser(users, passwords)");
            useCases.add("val signIn = SignIn(users, passwords)");
            memory.addAll(List.of("InMemoryUsers()", "Pbkdf2PasswordHasher()"));
            exposed.addAll(List.of("ExposedUsers()", "Pbkdf2PasswordHasher()"));
        }
        StringBuilder text = new StringBuilder();
        if (parameters.isEmpty()) {
            text.append("class Wiring {\n");
        } else {
            text.append("class Wiring(\n");
            parameters.forEach(parameter -> text.append("    ").append(parameter).append(",\n"));
            text.append(") {\n");
            useCases.forEach(useCase -> text.append("    ").append(useCase).append("\n"));
            text.append("\n");
        }
        text.append("    companion object {\n");
        text.append("        fun inMemory(): Wiring = Wiring(").append(String.join(", ", memory)).append(")\n");
        if (options.database()) text.append("\n        fun exposed(): Wiring = Wiring(").append(String.join(", ", exposed)).append(")\n");
        text.append("    }\n}\n");
        return kotlinFile(packageName, imports, text.toString());
    }

    private static void writeModuleBuild(Path module, boolean ktor, List<String> dependencies) throws IOException {
        Files.createDirectories(module);
        StringBuilder text = new StringBuilder("plugins {\n    id(\"").append(ktor ? "ktor-routes-conventions" : "kotlin-conventions").append("\")\n}\n");
        if (!dependencies.isEmpty()) {
            text.append("\ndependencies {\n");
            dependencies.forEach(dependency -> text.append("    ").append(dependency).append("\n"));
            text.append("}\n");
        }
        Files.writeString(module.resolve("build.gradle.kts"), text.toString());
    }

    private static String kotlinFile(String packageName, List<String> imports, String body) {
        StringBuilder text = new StringBuilder("package ").append(packageName).append("\n\n");
        List<String> sorted = sortImports(imports.stream()
            .filter(name -> !name.substring(0, Math.max(0, name.lastIndexOf('.'))).equals(packageName))
            .collect(Collectors.toList()));
        if (!sorted.isEmpty()) {
            sorted.forEach(name -> text.append("import ").append(name).append("\n"));
            text.append("\n");
        }
        return text.append(body).toString();
    }

    private static List<String> sortImports(List<String> imports) {
        List<String> others = new ArrayList<>();
        List<String> java = new ArrayList<>();
        List<String> javax = new ArrayList<>();
        List<String> kotlin = new ArrayList<>();
        for (String name : imports.stream().distinct().sorted().collect(Collectors.toList())) {
            if (name.startsWith("java.")) java.add(name);
            else if (name.startsWith("javax.")) javax.add(name);
            else if (name.startsWith("kotlin.")) kotlin.add(name);
            else others.add(name);
        }
        List<String> result = new ArrayList<>(others);
        result.addAll(java);
        result.addAll(javax);
        result.addAll(kotlin);
        return result;
    }

    private static String mergeImports(String source, List<String> extra) {
        List<String> lines = source.lines().collect(Collectors.toList());
        List<String> imports = new ArrayList<>(extra);
        int first = -1;
        int last = -1;
        for (int index = 0; index < lines.size(); index++) {
            if (lines.get(index).startsWith("import ")) {
                if (first < 0) first = index;
                last = index;
                imports.add(lines.get(index).substring("import ".length()));
            }
        }
        List<String> result = new ArrayList<>(lines.subList(0, first));
        sortImports(imports).forEach(name -> result.add("import " + name));
        result.addAll(lines.subList(last + 1, lines.size()));
        return String.join("\n", result) + "\n";
    }

    private static void writeReleasePlease(Path directory, String name, Railway railway) throws IOException {
        Files.writeString(directory.resolve("version.txt"), "0.1.0\n");
        Files.writeString(directory.resolve(".release-please-manifest.json"), "{\n  \".\": \"0.1.0\"\n}\n");
        Files.writeString(directory.resolve("release-please-config.json"), RELEASE_PLEASE_CONFIG.replace("__NAME__", name));
        Files.createDirectories(directory.resolve(".github/workflows"));
        String workflow = railway != null && railway.fromReleasePlease()
            ? RELEASE_WORKFLOW.replace("      - uses: googleapis/", "      - id: release\n        uses: googleapis/")
                .replace("    runs-on: ubuntu-latest\n", "    runs-on: ubuntu-latest\n    outputs:\n"
                    + "      release_created: ${{ steps.release.outputs.release_created }}\n"
                    + "      tag_name: ${{ steps.release.outputs.tag_name }}\n")
                + RELEASE_DEPLOY_JOB
            : RELEASE_WORKFLOW;
        Files.writeString(directory.resolve(".github/workflows/release.yml"), workflow);
    }

    private static void writeRailway(Path directory, String name, boolean auth, boolean database, Railway railway) throws IOException {
        Path folder = directory.resolve(".railway");
        Files.createDirectories(folder);
        Files.writeString(directory.resolve("package.json"), RAILWAY_PACKAGE.replace("__NAME__", name));
        Files.writeString(folder.resolve("railway.ts"), railwayConfig(name, auth, database));
        Files.createDirectories(directory.resolve(".github/workflows"));
        Files.writeString(directory.resolve(".github/workflows/railway-config.yml"), RAILWAY_CONFIG_WORKFLOW);
        String trigger = switch (railway.deployOn()) {
            case "release" -> railway.releasePlease()
                ? "  workflow_call:\n    inputs:\n      ref:\n        required: true\n        type: string\n"
                : "  release:\n    types: [published]\n";
            case "branch" -> "  push:\n    branches: [" + railway.branch() + "]\n";
            default -> "  push:\n    branches: [main]\n";
        };
        String checkout = railway.fromReleasePlease() ? "        with:\n          ref: ${{ inputs.ref }}\n          persist-credentials: false\n" : "        with:\n          persist-credentials: false\n";
        Files.writeString(
            directory.resolve(".github/workflows/deploy.yml"),
            DEPLOY_WORKFLOW.replace("__TRIGGER__\n", trigger).replace("__CHECKOUT__\n", checkout).replace("__NAME__", name));
    }

    private static String railwayConfig(String name, boolean auth, boolean database) {
        List<String> imports = new ArrayList<>(List.of("defineRailway", "project", "service"));
        if (database) imports.add("postgres");
        if (auth) imports.add("preserve");
        StringBuilder env = new StringBuilder();
        if (database) env.append("            DATABASE_URL: db.env.DATABASE_URL,\n");
        if (auth) env.append("            SESSION_SECRET: preserve(),\n            COOKIE_SECURE: 'true',\n");
        StringBuilder text = new StringBuilder("import { ")
            .append(imports.stream().sorted().collect(Collectors.joining(", ")))
            .append(" } from 'railway/iac';\n\nexport default defineRailway(() => {\n");
        if (database) text.append("    const db = postgres('postgres');\n");
        text.append("    const app = service('").append(name).append("', {\n");
        text.append("        healthcheck: '/_ktor-svelte/health'");
        if (env.length() > 0) text.append(",\n        env: {\n").append(env).append("        }");
        text.append(",\n    });\n\n");
        text.append("    return project('").append(name).append("', {\n");
        text.append("        resources: [").append(database ? "db, app" : "app").append("],\n    });\n});\n");
        return text.toString();
    }

    private static void writeAgentFiles(Path directory, AgentGuide guide) throws IOException {
        Files.writeString(directory.resolve("AGENTS.md"), agentGuide(guide));
        Files.writeString(directory.resolve("CLAUDE.md"), "@AGENTS.md\n");
        Files.createDirectories(directory.resolve(".claude"));
        Files.writeString(directory.resolve(".claude/settings.json"), agentSettings(guide.manager()));
    }

    private static String agentSettings(String manager) {
        List<String> allowed = List.of(
            "Bash(./gradlew:*)",
            "Bash(gradlew.bat:*)",
            "Bash(" + manager + " install)",
            "Bash(" + manager + " run:*)",
            "Bash(git status)",
            "Bash(git diff:*)",
            "Bash(git log:*)");
        return "{\n"
            + "  \"$schema\": \"https://json.schemastore.org/claude-code-settings.json\",\n"
            + "  \"permissions\": {\n"
            + "    \"allow\": [\n"
            + allowed.stream().map(rule -> "      \"" + rule + "\"").collect(Collectors.joining(",\n")) + "\n"
            + "    ],\n"
            + "    \"deny\": [\n"
            + "      \"Read(./.env)\"\n"
            + "    ]\n"
            + "  }\n"
            + "}\n";
    }

    private static Feature example(Hexagon hexagon) {
        return hexagon.first().orElse(new Feature("orders", "Order"));
    }

    private static void appendAgentFeatureModules(StringBuilder text, AgentGuide guide) {
        text.append("- `app/`: the only starter. `Application.kt` starts Ktor, installs ktor-svelte and registers each feature's routes. `Wiring.kt` picks an adapter for every port and builds the use cases.\n");
        text.append("- `kernel/`: `DomainException` with its kinds `Invalid`, `NotFound`, `Conflict` and `Forbidden`").append(guide.auth() ? ", and `UserId`" : "").append(". It has no dependencies.\n");
        text.append("- `platform/`: `Settings.kt` reads every setting once at start with ktor-svelte's `environment { }` and fails with a list of what is missing. Add new settings there, never call `env()` elsewhere. ");
        text.append("`Errors.kt` turns `DomainException` into 422, 404, 409 or 403, and `ApiException(status, message)` into any other status.");
        text.append(guide.database() ? " `Database.kt` has the connection pool and `dbQuery { }`." : "");
        text.append(guide.auth() ? " `Sessions.kt` owns the session: protect routes with `authenticate(SESSION)` and read the user with `call.userId()`." : "").append("\n");
        for (Feature feature : guide.hexagon().features()) {
            text.append("- `features/").append(feature.name()).append("/`: `").append(feature.aggregate()).append("` at `/api/").append(feature.name()).append("`, with its page in `frontend/src/routes/").append(feature.name()).append("`.\n");
        }
        if (guide.auth()) text.append("- `features/auth/`: sessions, register, login and logout. Wrap protected routes in `authenticate(\"session\")`.\n");
        if (guide.flyway()) text.append("- `app/src/main/resources/db/migration`: the Flyway migrations.\n");
    }

    private static void appendAgentLayers(StringBuilder text, AgentGuide guide) {
        text.append("- `bootstrap/`: the only starter. `Application.kt` starts Ktor, installs ktor-svelte and registers the routes. `Wiring.kt` picks an adapter for every port and builds the use cases. ");
        text.append("`Settings.kt` reads every setting once at start with ktor-svelte's `environment { }` and fails with a list of what is missing. Add new settings there, never call `env()` elsewhere.\n");
        text.append("- `api/`: the Ktor routes and their `@Serializable` DTOs. `Errors.kt` turns `DomainException` into 422, 404, 409 or 403, and `ApiException(status, message)` into any other status.");
        text.append(guide.auth() ? " `Sessions.kt` owns the session: protect routes with `authenticate(SESSION)` and read the user with `call.userId()`." : "").append("\n");
        text.append("- `app/`: the use cases.\n");
        text.append("- `infrastructure/`: the adapters behind the ports, `InMemory...`").append(guide.database() ? " and `Exposed...` with their tables" : "").append(".");
        text.append(guide.database() ? " `Database.kt` has the connection pool and `dbQuery { }`." : "").append("\n");
        text.append("- `domain/`: entities, value objects and the ports they need, and `DomainException` with its kinds `Invalid`, `NotFound`, `Conflict` and `Forbidden`").append(guide.auth() ? ", and `UserId`" : "").append(". It has no dependencies.\n");
        for (Feature feature : guide.hexagon().features()) {
            text.append("- `").append(feature.name()).append("`: `").append(feature.aggregate()).append("` at `/api/").append(feature.name()).append("`, in the `").append(feature.name()).append("` package of each module, with its page in `frontend/src/routes/").append(feature.name()).append("`.\n");
        }
        if (guide.auth()) text.append("- `auth`: sessions, register, login and logout, in the `auth` package of each module. Wrap protected routes in `authenticate(\"session\")`.\n");
        if (guide.flyway()) text.append("- `bootstrap/src/main/resources/db/migration`: the Flyway migrations.\n");
    }

    private static void appendAgentFeatureArchitecture(StringBuilder text, AgentGuide guide) {
        Feature first = example(guide.hexagon());
        text.append("## Architecture\n\n");
        text.append("The backend is hexagonal. Every feature is three Gradle modules in `features/<name>/`, and each one only sees the layer below it, so a wrong import does not compile:\n\n");
        text.append("- `domain`: aggregates and value objects, such as `").append(first.aggregate()).append("Name`, that check their own rules and throw `DomainException.Invalid`. They may use `kernel` and nothing else: no Ktor, no Exposed, no serialization.\n");
        text.append("- `application`: one class per use case, named for what it does, such as `Create").append(first.aggregate()).append("`, with a single `suspend operator fun invoke`. ");
        text.append("Ports are interfaces named as plural nouns, such as `").append(plural(first.aggregate())).append("`. Never call anything a service, store or repository.\n");
        text.append("- `adapters`: the `web` package has Ktor routes and `@Serializable` DTOs. Map domain objects to DTOs here, so the domain never becomes the API. ");
        text.append("The `persistence` package has `InMemory...` and ").append(guide.database() ? "`Exposed...` " : "other ").append("implementations of the ports.\n\n");
        text.append("Rules:\n\n");
        text.append("- A feature never depends on another feature. Give it a port of its own and let `app/Wiring.kt` plug in an adapter that calls the other feature's use case.\n");
        text.append("- Only `app` knows which adapter fills which port. Add every new use case to `Wiring.kt`, and every new route function to `Application.kt`.\n");
        appendAgentCommonRules(text, guide, "app");
        if (guide.hexagon().first().isPresent()) {
            text.append("To add a feature, copy `features/").append(first.name()).append("` with its three modules, rename the packages, the classes and the `projects.features.").append(accessor(first.name())).append("` accessors, add its three modules to `settings.gradle.kts` and its `adapters` module to `app/build.gradle.kts`, then wire it in `Wiring.kt` and `Application.kt`.\n\n");
        } else {
            text.append("To add a feature, create `features/<name>/domain`, `application` and `adapters`. Their build files apply `kotlin-conventions`, or `ktor-routes-conventions` for `adapters`, and depend on `projects.kernel`, the feature's `domain`, and its `application` plus `projects.platform`. ");
            text.append("Add the three modules to `settings.gradle.kts` and the `adapters` module to `app/build.gradle.kts`, then wire it in `Wiring.kt` and `Application.kt`.\n\n");
        }
    }

    private static void appendAgentLayerArchitecture(StringBuilder text, AgentGuide guide) {
        Feature first = example(guide.hexagon());
        text.append("## Architecture\n\n");
        text.append("The backend is hexagonal, in five Gradle modules. Each module only has the ones below it on its classpath, so a wrong import does not compile:\n\n");
        text.append("- `domain`: entities and value objects, such as `").append(first.aggregate()).append("Name`, that check their own rules and throw `DomainException.Invalid`, and the ports, interfaces named as plural nouns such as `").append(plural(first.aggregate())).append("`. ");
        text.append("No Ktor, no Exposed, no serialization. Never call anything a service, store or repository.\n");
        text.append("- `app`: one class per use case, named for what it does, such as `Create").append(first.aggregate()).append("`, with a single `suspend operator fun invoke`. It sees only `domain`.\n");
        text.append("- `api`: Ktor routes and `@Serializable` DTOs. Map domain objects to DTOs here, so the domain never becomes the API. It sees `app` and `domain`, never `infrastructure`.\n");
        text.append("- `infrastructure`: the implementations of the ports, `InMemory...`").append(guide.database() ? " and `Exposed...` with their tables" : "").append(". It sees only `domain`.\n");
        text.append("- `bootstrap`: `main()`, `Settings.kt` and `Wiring.kt`. It is the only module that sees all the others.\n\n");
        text.append("Rules:\n\n");
        text.append("- Group code by feature: each feature has a package of its name, such as `").append(first.name()).append("`, in every module. A feature never imports another feature's package. Give it a port of its own and let `bootstrap/Wiring.kt` plug in an adapter that calls the other feature's use case.\n");
        text.append("- Only `bootstrap` knows which adapter fills which port. Add every new use case to `Wiring.kt`, and every new route function to `Application.kt`.\n");
        appendAgentCommonRules(text, guide, "bootstrap");
        text.append("To add a feature, add a package of its name to each module: the entity and its port in `domain`, the use cases in `app`, the routes in `api` and the adapters in `infrastructure`");
        text.append(guide.hexagon().first().map(feature -> ", following the `" + feature.name() + "` packages").orElse("")).append(". Then wire it in `Wiring.kt` and `Application.kt`.\n\n");
    }

    private static void appendAgentCommonRules(StringBuilder text, AgentGuide guide, String starter) {
        text.append("- Throw the `DomainException` kind that fits: `NotFound`, `Conflict` or `Forbidden` instead of returning null or a flag.\n");
        if (guide.auth()) text.append("- Feature data belongs to the signed-in user: routes sit in `authenticate(SESSION)`, use cases take the `UserId` from `call.userId()`, and ports read only what that owner has.\n");
        text.append("- Test use cases with the in-memory adapters. Every adapter of a port runs the same `...Contract` test");
        text.append(guide.database() ? ", the Exposed one against Postgres in Testcontainers, which is skipped without Docker" : "").append(". `ApplicationTest` runs the whole app with `Wiring.inMemory()`.\n");
        text.append("- `ArchitectureTest` in `").append(starter).append("` checks these rules on every `./gradlew check`. Fix the code, never the test.\n");
        text.append("- New ids are `kotlin.uuid.Uuid.random()`, never `java.util.UUID`.\n\n");
    }

    private static String agentGuide(AgentGuide guide) {
        String source = guide.flatPackages() ? "src/main/kotlin" : "src/main/kotlin/" + guide.packageName().replace('.', '/');
        String buildFile = guide.hexagon() == null ? "build.gradle.kts" : guide.hexagon().starter() + "/build.gradle.kts";
        StringBuilder text = new StringBuilder("# ").append(guide.name()).append("\n\n");
        text.append("A Ktor backend and a SvelteKit frontend, served from one JAR on one port by [ktor-svelte](https://nijasc.github.io/ktor-svelte). ");
        text.append("The Kotlin package is `").append(guide.packageName()).append("`, and the frontend uses ").append(guide.manager()).append(".\n\n");
        if (guide.libraryGuide()) {
            text.append("Read `frontend/src/lib/ktor-svelte/AGENTS.md` before frontend work. It is generated, always current, and lists the helpers and components this project has.\n\n");
        }

        text.append("## Commands\n\n");
        text.append("Run them from the project root. On Windows, use `gradlew.bat` instead of `./gradlew`.\n\n");
        text.append("| Task | Command |\n|---|---|\n");
        text.append("| Run everything for development, then open http://localhost:8080 | `./gradlew svelteDevAll` |\n");
        if (guide.database()) text.append("| Start Postgres first | `docker compose up -d` |\n");
        text.append("| Kotlin tests and ktlint | `./gradlew check` |\n");
        text.append("| Frontend type check | `./gradlew svelteCheck` |\n");
        text.append("| Frontend lint | `./gradlew svelteRun --script=lint` |\n");
        text.append("| Format everything | `./gradlew ktlintFormat` and `./gradlew svelteRun --script=format` |\n");
        if (guide.generateTs()) text.append("| Regenerate the TypeScript client after changing a route or a DTO | `./gradlew svelteGenerateTs` |\n");
        text.append("| Regenerate frontend files after changing `svelte { }` in `").append(buildFile).append("` | `./gradlew svelteSync` |\n");
        if (guide.flyway()) text.append("| Write the next migration after changing a table | `./gradlew generateMigrations` |\n");
        text.append("| Build the JAR | `./gradlew buildFatJar` |\n");
        if (guide.docker()) text.append("| Build the container image | `docker build -t ").append(guide.name()).append(" .` |\n");
        text.append("| Find out why something does not work | `./gradlew svelteDoctor` |\n\n");
        text.append("Add frontend packages with `").append(guide.manager()).append("` in `frontend/`. Gradle runs the package manager for every other task.\n\n");

        text.append("## Where things are\n\n");
        if (guide.hexagon() == null) {
            text.append("- `").append(source).append("/Application.kt`: starts Ktor, installs ktor-svelte and registers the routes.\n");
            text.append("- `").append(source).append("/Env.kt`: `env()` and `requireEnv()` read the environment, then `.env`.\n");
            text.append("- `").append(source).append("/Errors.kt`: turns exceptions into JSON problems. Throw `ApiException(status, message)` for an error the user should see.\n");
            if (guide.auth()) text.append("- `").append(source).append("/Auth.kt`: sessions, register, login and logout. Wrap protected routes in `authenticate(\"session\")`.\n");
            if (guide.database()) text.append("- `").append(source).append("/Database.kt`: the connection pool and Exposed").append(guide.flyway() ? ", with Flyway migrations in `src/main/resources/db/migration`" : "").append(".\n");
        } else {
            if (guide.hexagon().layered()) appendAgentLayers(text, guide);
            else appendAgentFeatureModules(text, guide);
        }
        text.append("- `frontend/src/routes`: the pages. `frontend/src/lib`: your own frontend code.\n");
        if (guide.i18n()) text.append("- `frontend/messages/<locale>.json`: the texts. Use `m.key()` in Svelte and `call.messages` in Kotlin.\n");
        text.append("- `").append(buildFile).append("`: dependencies and the `svelte { }` block, which configures frontend libraries. `gradle/libs.versions.toml`: every version.\n");
        text.append("- `.env.example`: every setting the app reads. `.env` holds local secrets and is never committed or printed.\n\n");

        text.append("## How the backend and frontend fit together\n\n");
        text.append("- API routes live under `/api`. Every other path is the SvelteKit app, built as static files.\n");
        if (guide.generateTs()) {
            text.append("- The frontend calls the API only through the generated client: `import { api } from '#api'`, then `await api.notes.list()`. Do not call `fetch` for `/api` by hand.\n");
            text.append("- Request and response bodies are `@Serializable` Kotlin classes. Their types, `empty()`, `bounds` and `validate()` appear in `#api` after `svelteGenerateTs`, which also runs when the app restarts in development. Commit the generated files.\n");
            text.append("- Put limits on DTO properties with `@JsonSchema` annotations such as `@JsonSchema.MaxLength(200)`, and extra rules with `Validated`. The server and the browser then check the same rules.\n");
        } else {
            text.append("- Request and response bodies are `@Serializable` Kotlin classes. The frontend calls them with `fetch('/api/...')`.\n");
        }
        text.append("- Keep business rules in Kotlin. Svelte components show data and collect input.\n\n");

        if (guide.hexagon() != null) {
            if (guide.hexagon().layered()) appendAgentLayerArchitecture(text, guide);
            else appendAgentFeatureArchitecture(text, guide);
        }

        if (guide.database()) {
            text.append("## Database\n\n");
            text.append(guide.flyway()
                ? "Tables change only through migrations. Never edit a migration that has run. After changing an Exposed table, run `./gradlew generateMigrations` and review the new file.\n\n"
                : "Missing tables are created when the app starts, but existing ones are never changed. Add Flyway before you need to change a table that holds data.\n\n");
            if (guide.exposedTime()) {
                text.append("For dates and times, use the columns from `org.jetbrains.exposed.v1.datetime`: `timestamp` for a moment as `kotlin.time.Instant`, ");
                text.append("`date` for a `kotlinx.datetime.LocalDate`, `datetime` for a `LocalDateTime`. Use the same types in DTOs, and the TypeScript client gets `IsoDateTime` and `IsoDate`.\n\n");
            }
        }

        if (guide.railway() != null) {
            text.append("## Deployment\n\n");
            text.append("The app runs on Railway and deploys on ").append(guide.railway().trigger()).append(" through `.github/workflows/deploy.yml`. ");
            text.append("The infrastructure is code in `.railway/railway.ts`: change services, databases and variables there, never in the Railway dashboard. ");
            text.append("A pull request that touches `.railway/` gets a plan comment, and merging applies it. Run `railway config plan` locally to preview a change. ");
            text.append("Secrets stay in Railway: `preserve()` keeps their values, so never write a secret into the file.\n\n");
        }

        text.append("## Files you must not edit\n\n");
        if (guide.generateTs()) text.append("- `frontend/src/lib/api/`: the generated client. Change the Kotlin side and regenerate.\n");
        text.append("- `frontend/src/lib/ktor-svelte/`, `frontend/vite.config.ts` and any file that starts with \"Generated by ktor-svelte\". Change `build.gradle.kts` and run `./gradlew svelteSync`. Your own Vite settings go in `frontend/vite.user.ts`.\n");
        if (guide.releasePlease()) text.append("- `version.txt`, `.release-please-manifest.json` and `CHANGELOG.md`: release-please owns them.\n");
        text.append("\n");

        text.append("## Conventions\n\n");
        text.append("- Kotlin follows ktlint's official style with lines up to 140 characters. The frontend uses Prettier and ESLint.\n");
        text.append("- Keep versions in `gradle/libs.versions.toml` and reference them as `libs.*`.\n");
        text.append(guide.hexagon() == null
            ? "- Read a new setting with `env()` or `requireEnv()`, and list it in `.env.example` and the README in the same change.\n"
            : "- Add a new setting to `" + (guide.hexagon().layered() ? "bootstrap" : "platform") + "/Settings.kt`, and list it in `.env.example` and the README in the same change.\n");
        if (guide.commitCheck() || guide.releasePlease()) {
            text.append("- Commit messages follow Conventional Commits: `type(scope): summary` with `feat`, `fix`, `docs`, `test`, `build`, `ci`, `refactor` or `chore`");
            text.append(guide.releasePlease() ? ". `feat` and `fix` become release notes, so describe what users notice.\n" : ".\n");
        }
        if (guide.dependabot()) text.append("- Dependabot pull requests that change a library ktor-svelte configures need `./gradlew svelteSync` and a commit of the generated files.\n");
        if (guide.actions()) text.append("- CI runs `./gradlew check buildFatJar svelteCheck` and the frontend lint on every push, so run them before you finish.\n");
        text.append("\n");

        text.append("## Before you finish\n\n");
        text.append("1. `./gradlew check svelteCheck` passes.\n");
        text.append("2. `./gradlew svelteRun --script=lint` passes. If it does not, run the format commands first.\n");
        if (guide.generateTs()) text.append("3. If a route or DTO changed, `./gradlew svelteGenerateTs` ran and its output is part of the change.\n");
        else text.append("3. If frontend settings changed, `./gradlew svelteSync` ran and its output is part of the change.\n");
        text.append("4. The README and `.env.example` describe any new command or setting.\n\n");

        text.append("## Learn more\n\n");
        text.append("The ktor-svelte docs are at https://nijasc.github.io/ktor-svelte. `./gradlew svelteDoctor` checks the setup and links to the right page.\n");
        return text.toString();
    }

    private static void writeDependabot(Path directory, String manager, boolean actions, boolean railway) throws IOException {
        StringBuilder text = new StringBuilder("version: 2\nupdates:\n");
        text.append(dependabotEntry("gradle", "/", "gradle"));
        text.append(dependabotEntry(manager.equals("bun") ? "bun" : "npm", "/frontend", "frontend"));
        if (railway) text.append(dependabotEntry("npm", "/", "railway"));
        if (actions) text.append(dependabotEntry("github-actions", "/", "actions"));
        Files.createDirectories(directory.resolve(".github"));
        Files.writeString(directory.resolve(".github/dependabot.yml"), text.toString());
    }

    private static String dependabotEntry(String ecosystem, String folder, String group) {
        return "  - package-ecosystem: " + ecosystem + "\n"
            + "    directory: " + folder + "\n"
            + "    schedule:\n"
            + "      interval: weekly\n"
            + "    groups:\n"
            + "      " + group + ":\n"
            + "        patterns:\n"
            + "          - \"*\"\n";
    }

    private void writeLicense(Path directory, String license, String holder) throws Exception {
        String source = download(LICENSE_TEXTS + license.toLowerCase(Locale.ROOT) + ".txt");
        List<String> lines = source.lines().collect(Collectors.toList());
        int start = lines.indexOf("---");
        int end = start < 0 ? -1 : lines.subList(start + 1, lines.size()).indexOf("---") + start + 1;
        if (start != 0 || end <= start) throw new SetupException("Could not read the " + license + " license text.");
        String text = String.join("\n", lines.subList(end + 1, lines.size())).strip()
            .replace("[year]", String.valueOf(java.time.Year.now().getValue()))
            .replace("[fullname]", holder);
        Files.writeString(directory.resolve("LICENSE"), text + "\n");
        Files.writeString(
            directory.resolve("README.md"),
            "## License\n\n" + license + ", see [LICENSE](LICENSE).\n",
            java.nio.file.StandardOpenOption.APPEND);
    }

    private static Optional<String> gitUserName() {
        if (!isOnPath("git")) return Optional.empty();
        try {
            Process process = new ProcessBuilder("git", "config", "user.name").redirectError(ProcessBuilder.Redirect.DISCARD).start();
            String output = new String(process.getInputStream().readAllBytes()).trim();
            return process.waitFor() == 0 && LICENSE_HOLDER.matcher(output).matches() ? Optional.of(output) : Optional.empty();
        } catch (IOException | InterruptedException failure) {
            return Optional.empty();
        }
    }

    private static void writeCommitHook(Path directory) throws IOException {
        Path hooks = directory.resolve(".githooks");
        Files.createDirectories(hooks);
        Path hook = hooks.resolve("commit-msg");
        Files.writeString(hook, COMMIT_MSG_HOOK);
        hook.toFile().setExecutable(true);
        Files.writeString(directory.resolve(".gitattributes"), "/.githooks/** text eol=lf\n");
    }

    private static void writeBuildLogic(Path directory, Hexagon modules, String packageName, boolean flatPackages) throws IOException {
        boolean hexagon = modules != null;
        Path logic = directory.resolve("build-logic");
        Files.createDirectories(logic.resolve("src/main/kotlin"));
        Files.writeString(logic.resolve("settings.gradle.kts"), BUILD_LOGIC_SETTINGS);
        String build = hexagon && flatPackages
            ? BUILD_LOGIC_BUILD.replace("    implementation(libs.ktlint.gradle.plugin)\n", "    implementation(libs.ktlint.gradle.plugin)\n    implementation(libs.idea.ext.gradle.plugin)\n")
            : BUILD_LOGIC_BUILD;
        Files.writeString(logic.resolve("build.gradle.kts"), build);
        Files.writeString(logic.resolve("src/main/kotlin/kotlin-conventions.gradle.kts"), hexagon ? hexagonConventions(packageName, flatPackages, modules) : KOTLIN_CONVENTIONS);
        if (hexagon) Files.writeString(logic.resolve("src/main/kotlin/ktor-routes-conventions.gradle.kts"), KTOR_ROUTES_CONVENTIONS);
    }

    private static String hexagonConventions(String packageName, boolean flatPackages, Hexagon hexagon) {
        StringBuilder text = new StringBuilder();
        if (flatPackages) text.append("import org.jetbrains.gradle.ext.packagePrefix\nimport org.jetbrains.gradle.ext.settings\n\n");
        text.append("plugins {\n");
        text.append("    id(\"org.jetbrains.kotlin.jvm\")\n");
        text.append("    id(\"org.jetbrains.kotlin.plugin.serialization\")\n");
        text.append("    id(\"org.jlleitschuh.gradle.ktlint\")\n");
        if (flatPackages) text.append("    idea\n    id(\"org.jetbrains.gradle.plugin.idea-ext\")\n");
        text.append("}\n\n");
        text.append("val libs = extensions.getByType<VersionCatalogsExtension>().named(\"libs\")\n\n");
        text.append("kotlin {\n    compilerOptions {\n        optIn.add(\"kotlin.uuid.ExperimentalUuidApi\")\n    }\n}\n\n");
        text.append("dependencies {\n");
        text.append("    \"testImplementation\"(platform(libs.findLibrary(\"junit-bom\").get()))\n");
        text.append("    \"testImplementation\"(libs.findLibrary(\"kotlin-test-junit5\").get())\n");
        text.append("    \"testRuntimeOnly\"(libs.findLibrary(\"junit-platform-launcher\").get())\n");
        text.append("}\n\n");
        text.append("tasks.withType<Test>().configureEach {\n    useJUnitPlatform()\n}\n\n");
        text.append("ktlint {\n    filter {\n        exclude { it.file.invariantSeparatorsPath.contains(\"/build/\") }\n    }\n}\n");
        if (flatPackages) {
            text.append("\nval basePackage = \"").append(packageName).append("\"\n");
            text.append("val modulePackage =\n");
            text.append("    when {\n");
            text.append("        path == \":").append(hexagon.starter()).append("\" -> basePackage\n");
            if (!hexagon.layered()) text.append("        path.startsWith(\":features:\") -> basePackage + \".\" + path.removePrefix(\":features:\").replace(':', '.')\n");
            text.append("        else -> \"$basePackage.${project.name}\"\n");
            text.append("    }\n\n");
            text.append("idea {\n    module {\n        settings {\n");
            text.append("            packagePrefix[\"src/main/kotlin\"] = modulePackage\n");
            text.append("            packagePrefix[\"src/test/kotlin\"] = modulePackage\n");
            text.append("        }\n    }\n}\n");
        }
        return text.toString();
    }

    private static void writeMigration(Path module, boolean auth, Hexagon hexagon, boolean exposedTime) throws IOException {
        Path migrations = module.resolve("src/main/resources/db/migration");
        Files.createDirectories(migrations);
        if (hexagon != null && hexagon.features().isEmpty() && !auth) return;
        List<String> tables = new ArrayList<>();
        if (hexagon == null) {
            tables.add(exposedTime
                ? "CREATE TABLE visits (\n    id SERIAL PRIMARY KEY,\n    at TIMESTAMP NOT NULL\n);\n"
                : "CREATE TABLE visits (\n    id SERIAL PRIMARY KEY\n);\n");
        } else {
            for (Feature feature : hexagon.features()) {
                String owner = auth ? "    owner_id VARCHAR(36) NOT NULL,\n" : "";
                tables.add("CREATE TABLE " + tableName(feature) + " (\n    id VARCHAR(36) PRIMARY KEY,\n" + owner + "    name VARCHAR(200) NOT NULL\n);\n");
            }
        }
        if (auth && hexagon != null) {
            tables.add("CREATE TABLE users (\n    id VARCHAR(36) PRIMARY KEY,\n    username VARCHAR(64) NOT NULL UNIQUE,\n    password_hash VARCHAR(255) NOT NULL\n);\n");
        } else if (auth) {
            tables.add("CREATE TABLE users (\n    username VARCHAR(64) PRIMARY KEY,\n    password_hash VARCHAR(255) NOT NULL\n);\n");
        }
        Files.writeString(migrations.resolve("V1__create_tables.sql"), String.join("\n", tables));
    }

    private static String databaseSource(boolean auth, boolean flyway, boolean exposedTime) {
        String source = databaseSource(auth, flyway);
        if (!exposedTime) return source;
        return mergeImports(
            source
                .replace("    val id = integer(\"id\").autoIncrement()\n", "    val id = integer(\"id\").autoIncrement()\n    val at = timestamp(\"at\")\n")
                .replace("    val visits: Long,\n)", "    val visits: Long,\n    val at: Instant,\n)")
                .replace("        val count =\n", "        val now = Clock.System.now()\n        val count =\n")
                .replace("Visits.insert { }", "Visits.insert { it[at] = now }")
                .replace("VisitCount(count)", "VisitCount(count, now)"),
            List.of("org.jetbrains.exposed.v1.datetime.timestamp", "kotlin.time.Clock", "kotlin.time.Instant"));
    }

    private static String databaseSource(boolean auth, boolean flyway) {
        if (!flyway) return DATABASE_KT.replace("__TABLES__", auth ? "Visits, Users" : "Visits");
        return DATABASE_KT
            .replace("import org.jetbrains.exposed.v1.jdbc.SchemaUtils\n", "")
            .replace("import org.jetbrains.exposed.v1.core.Table\n", "import org.flywaydb.core.Flyway\nimport org.jetbrains.exposed.v1.core.Table\n")
            .replace("transaction { SchemaUtils.create(__TABLES__) }", "Flyway\n            .configure()\n            .dataSource(dataSource)\n            .load()\n            .migrate()");
    }

    private static String versionCatalog(
        Versions versions, boolean auth, boolean database, boolean flyway, boolean flatPackages, boolean conventions, Hexagon hexagon, boolean exposedTime) {
        StringBuilder text = new StringBuilder("[versions]\n");
        text.append("kotlin = \"").append(versions.kotlin).append("\"\n");
        text.append("ktor = \"").append(versions.ktor).append("\"\n");
        text.append("ktor-svelte = \"").append(versions.release).append("\"\n");
        text.append("logback = \"").append(versions.logback).append("\"\n");
        text.append("ktlint = \"").append(versions.ktlint).append("\"\n");
        if (database) {
            text.append("exposed = \"").append(versions.exposed).append("\"\n");
            text.append("hikari = \"").append(versions.hikari).append("\"\n");
            text.append("postgresql = \"").append(versions.postgresql).append("\"\n");
        }
        if (flyway) text.append("flyway = \"").append(versions.flyway).append("\"\n");
        if (flatPackages) text.append("ideaExt = \"").append(versions.ideaExt).append("\"\n");
        if (hexagon != null) {
            text.append("junit = \"").append(versions.junit).append("\"\n");
            text.append("konsist = \"").append(KONSIST_VERSION).append("\"\n");
            if (hexagon.layered()) text.append("kotlinx-coroutines = \"").append(versions.coroutines).append("\"\n");
            if (database) text.append("testcontainers = \"").append(TESTCONTAINERS_VERSION).append("\"\n");
        }
        text.append("\n[libraries]\n");
        if (conventions) {
            text.append("kotlin-gradle-plugin = { module = \"org.jetbrains.kotlin:kotlin-gradle-plugin\", version.ref = \"kotlin\" }\n");
            text.append("kotlin-serialization-plugin = { module = \"org.jetbrains.kotlin:kotlin-serialization\", version.ref = \"kotlin\" }\n");
            text.append("ktlint-gradle-plugin = { module = \"org.jlleitschuh.gradle:ktlint-gradle\", version.ref = \"ktlint\" }\n");
        }
        if (hexagon != null) {
            text.append("ktor-compiler-plugin = { module = \"io.ktor:ktor-compiler-plugin\", version.ref = \"ktor\" }\n");
            text.append("ktor-server-core = { module = \"io.ktor:ktor-server-core\", version.ref = \"ktor\" }\n");
            text.append("ktor-server-routing-openapi = { module = \"io.ktor:ktor-server-routing-openapi\", version.ref = \"ktor\" }\n");
            text.append("ktor-svelte-server = { module = \"io.github.nijasc:ktor-svelte-server\", version.ref = \"ktor-svelte\" }\n");
            text.append("ktor-server-test-host = { module = \"io.ktor:ktor-server-test-host\", version.ref = \"ktor\" }\n");
            text.append("kotlin-test-junit5 = { module = \"org.jetbrains.kotlin:kotlin-test-junit5\", version.ref = \"kotlin\" }\n");
            text.append("junit-bom = { module = \"org.junit:junit-bom\", version.ref = \"junit\" }\n");
            text.append("junit-platform-launcher = { module = \"org.junit.platform:junit-platform-launcher\" }\n");
            text.append("konsist = { module = \"com.lemonappdev:konsist\", version.ref = \"konsist\" }\n");
            if (hexagon.layered()) text.append("kotlinx-coroutines-core = { module = \"org.jetbrains.kotlinx:kotlinx-coroutines-core\", version.ref = \"kotlinx-coroutines\" }\n");
            if (database) {
                text.append("testcontainers-postgresql = { module = \"org.testcontainers:testcontainers-postgresql\", version.ref = \"testcontainers\" }\n");
                text.append("testcontainers-junit-jupiter = { module = \"org.testcontainers:testcontainers-junit-jupiter\", version.ref = \"testcontainers\" }\n");
            }
            if (flatPackages) text.append("idea-ext-gradle-plugin = { module = \"org.jetbrains.gradle.plugin.idea-ext:org.jetbrains.gradle.plugin.idea-ext.gradle.plugin\", version.ref = \"ideaExt\" }\n");
        }
        text.append("ktor-server-netty = { module = \"io.ktor:ktor-server-netty\", version.ref = \"ktor\" }\n");
        text.append("ktor-server-status-pages = { module = \"io.ktor:ktor-server-status-pages\", version.ref = \"ktor\" }\n");
        if (auth) {
            text.append("ktor-server-auth = { module = \"io.ktor:ktor-server-auth\", version.ref = \"ktor\" }\n");
            text.append("ktor-server-sessions = { module = \"io.ktor:ktor-server-sessions\", version.ref = \"ktor\" }\n");
        }
        text.append("logback = { module = \"ch.qos.logback:logback-classic\", version.ref = \"logback\" }\n");
        if (database) {
            text.append("exposed-jdbc = { module = \"org.jetbrains.exposed:exposed-jdbc\", version.ref = \"exposed\" }\n");
            if (exposedTime) text.append("exposed-kotlin-datetime = { module = \"org.jetbrains.exposed:exposed-kotlin-datetime\", version.ref = \"exposed\" }\n");
            text.append("hikari = { module = \"com.zaxxer:HikariCP\", version.ref = \"hikari\" }\n");
            text.append("postgresql = { module = \"org.postgresql:postgresql\", version.ref = \"postgresql\" }\n");
        }
        if (flyway) {
            text.append("flyway-core = { module = \"org.flywaydb:flyway-core\", version.ref = \"flyway\" }\n");
            text.append("flyway-postgresql = { module = \"org.flywaydb:flyway-database-postgresql\", version.ref = \"flyway\" }\n");
        }
        text.append("\n[plugins]\n");
        if (!conventions) {
            text.append("kotlin-jvm = { id = \"org.jetbrains.kotlin.jvm\", version.ref = \"kotlin\" }\n");
            text.append("kotlin-serialization = { id = \"org.jetbrains.kotlin.plugin.serialization\", version.ref = \"kotlin\" }\n");
            text.append("ktlint = { id = \"org.jlleitschuh.gradle.ktlint\", version.ref = \"ktlint\" }\n");
        }
        if (flatPackages && hexagon == null) text.append("idea-ext = { id = \"org.jetbrains.gradle.plugin.idea-ext\", version.ref = \"ideaExt\" }\n");
        text.append("ktor = { id = \"io.ktor.plugin\", version.ref = \"ktor\" }\n");
        text.append("ktor-svelte = { id = \"io.github.nijasc.ktor-svelte\", version.ref = \"ktor-svelte\" }\n");
        return text.toString();
    }

    private static String envExample(String name, boolean auth, boolean database) {
        StringBuilder text = new StringBuilder("PORT=8080\n");
        if (auth) text.append("SESSION_SECRET=\nCOOKIE_SECURE=false\n");
        if (database) {
            String database_name = databaseName(name);
            text.append("DATABASE_URL=jdbc:postgresql://localhost:5432/").append(database_name).append("\n");
            text.append("POSTGRES_DB=").append(database_name).append("\nPOSTGRES_USER=app\nPOSTGRES_PASSWORD=\n");
        }
        return text.toString();
    }

    private static String localEnv(String name, boolean auth, boolean database) {
        return envExample(name, auth, database)
            .replace("SESSION_SECRET=\n", "SESSION_SECRET=" + randomSecret() + "\n")
            .replace("POSTGRES_PASSWORD=\n", "POSTGRES_PASSWORD=" + randomSecret() + "\n");
    }

    private static String databaseName(String name) {
        return name.toLowerCase(Locale.ROOT).replace('-', '_');
    }

    private static String randomSecret() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String projectReadme(
        String name, boolean auth, boolean database, boolean flyway, boolean flatPackages, boolean conventions, boolean docker,
        Hexagon hexagon, boolean releasePlease, boolean commitCheck, boolean dependabot, Railway railway, boolean exposedTime) {
        boolean modules = hexagon != null;
        String starter = modules ? hexagon.starter() + "/" : "";
        String jar = starter + "build/libs/" + name + "-all.jar";
        StringBuilder text = new StringBuilder("# ").append(name).append("\n\n");
        text.append("A Ktor app with a SvelteKit frontend, served from one JAR on one port by [ktor-svelte](https://github.com/nijasc/ktor-svelte).\n\n");
        text.append("## Develop\n\n```bash\n");
        if (database) text.append("docker compose up -d\n");
        text.append("./gradlew svelteDevAll\n```\n\n");
        text.append("Then open http://localhost:8080. In IntelliJ, run the `").append(modules ? hexagon.starter() + ": Dev" : "Dev").append("` configuration. On Windows, use `gradlew.bat`.\n\n");
        text.append("## Check\n\n```bash\n./gradlew check svelteCheck\n./gradlew svelteRun --script=lint\n```\n\n");
        text.append("Format with `./gradlew ktlintFormat` and `./gradlew svelteRun --script=format`.\n\n");
        text.append("## Build\n\n```bash\n./gradlew buildFatJar\njava -jar ").append(jar).append("\n```\n\n");
        if (docker) {
            text.append("## Docker\n\n```bash\ndocker build -t ").append(name).append(" .\ndocker run -p 8080:8080 --env-file .env ").append(name).append("\n```\n\n");
            if (database) text.append("Inside a container, `localhost` is the container itself, so point `DATABASE_URL` at your database host.\n\n");
        }
        text.append("## Configuration\n\nThe app reads the environment first, then the nearest `.env` file, starting in the working directory. `.env.example` lists every setting, and `.env` is not committed.\n\n");
        text.append("| Setting | Purpose |\n|---|---|\n| `PORT` | HTTP port, 8080 by default |\n");
        if (auth) {
            text.append("| `SESSION_SECRET` | Signs session cookies, at least 32 characters. Without it, a new one is made at each start and everyone is signed out |\n");
            text.append("| `COOKIE_SECURE` | Send the session cookie over HTTPS only. Defaults to `true`, so set `false` only for local HTTP |\n");
        }
        if (database) {
            text.append("| `DATABASE_URL` | JDBC URL of the Postgres database, or a `postgresql://user:password@host:port/name` URL that carries the user and password too |\n");
            text.append("| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | Used by `compose.yaml` and by the app |\n");
        }
        text.append("\n");
        if (modules && hexagon.layered()) appendLayers(text, hexagon, auth, database, flatPackages);
        else if (modules) appendArchitecture(text, hexagon, auth, database, flatPackages);
        if (auth) {
            text.append("## Sign in\n\n");
            if (modules && hexagon.layered()) {
                text.append("The `auth` packages sign users in with cookie sessions. `RegisterUser` and `SignIn` in `app` are the use cases, `Users` and `PasswordHasher` in `domain` the ports, and `Pbkdf2PasswordHasher` in `infrastructure` hashes passwords with PBKDF2. ");
                text.append("`api`'s `AuthRoutes.kt` has the register, login, logout and current user routes. Wrap your own routes in `authenticate(\"session\")`. ");
                text.append(database ? "Users are stored in Postgres by `ExposedUsers`. " : "`InMemoryUsers` keeps users in memory, so they are gone after a restart. Add a database adapter for `Users` before going live. ");
            } else if (modules) {
                text.append("The `auth` feature in `features/auth` signs users in with cookie sessions. `RegisterUser` and `SignIn` are its use cases, `Users` and `PasswordHasher` its ports, and `Pbkdf2PasswordHasher` hashes passwords with PBKDF2. ");
                text.append("`adapters/web/AuthRoutes.kt` has the register, login, logout and current user routes. Wrap your own routes in `authenticate(\"session\")`. ");
                text.append(database ? "Users are stored in Postgres by `ExposedUsers`. " : "`InMemoryUsers` keeps users in memory, so they are gone after a restart. Add a database adapter for `Users` before going live. ");
            } else {
                text.append("`Auth.kt` has the register, login, logout and current user routes, with passwords hashed by PBKDF2. Wrap your own routes in `authenticate(\"session\")`. ");
                text.append(database ? "Users are stored in Postgres. " : "Users are kept in memory, so they are gone after a restart. Replace `UserStore` before going live. ");
            }
            text.append("Registration is open and login has no rate limit, so restrict both before going live. The pages in `frontend/src/routes/login` and `frontend/src/routes/account` use `frontend/src/lib/auth.ts`.\n\n");
        }
        if (database) {
            String migrations = starter + "src/main/resources/db/migration";
            String databaseFile = !modules ? "`Database.kt`" : hexagon.layered() ? "`infrastructure`'s `Database.kt`" : "`platform`'s `Database.kt`";
            text.append("## Database\n\n`docker compose up -d` starts Postgres on this machine, using the settings in `.env`. ");
            text.append(flyway
                ? databaseFile + " connects when the app starts and Flyway runs any new migration in `" + migrations + "`. Add a new file for each change and never edit one that has already run: after changing a table, `./gradlew generateMigrations` writes the next one for you. "
                : databaseFile + " connects when the app starts and creates missing tables, but it does not change existing ones. ");
            text.append(modules
                ? "Each table sits next to its `Exposed` adapter, and `dbQuery { }` runs a block in a transaction off the request thread.\n\n"
                : "`POST /api/visits` shows the pattern with a small example table, so replace it with your own.\n\n");
            if (exposedTime) {
                text.append("Exposed's date and time module is included: `timestamp`, `date` and `datetime` columns from `org.jetbrains.exposed.v1.datetime` read and write `kotlin.time.Instant` and kotlinx-datetime values");
                text.append(modules ? ".\n\n" : ", as the `at` column of the example table shows.\n\n");
            }
        }
        if (!modules && (flatPackages || conventions)) {
            text.append("## Project layout\n\n");
            if (flatPackages) text.append("Kotlin files sit directly in `src/main/kotlin`, without package folders. The `idea-ext` plugin in `build.gradle.kts` sets a package prefix, so IntelliJ creates new files in the right package. Reload the Gradle project if IntelliJ does not pick it up.\n\n");
            if (conventions) text.append("`build-logic` holds the `kotlin-conventions` plugin with the Kotlin and ktlint setup. To add a module, add it to `settings.gradle.kts` and apply `id(\"kotlin-conventions\")` in its build file.\n\n");
        }
        if (releasePlease) {
            text.append("## Releases\n\n");
            text.append("[release-please](https://github.com/googleapis/release-please) reads the commit messages on `main` and keeps a release pull request open. Merging it raises the version in `version.txt`, which `").append(starter).append("build.gradle.kts").append("` uses, writes `CHANGELOG.md` and creates the GitHub release. ");
            text.append("`feat` raises the minor version, `fix` the patch version, and a `!` after the type marks a breaking change. ");
            text.append("In the repository settings, under Actions, allow GitHub Actions to create pull requests. Never edit `version.txt` or `.release-please-manifest.json` by hand.\n\n");
        }
        if (railway != null) appendRailwayGuide(text, name, auth, database, railway);
        if (dependabot) {
            text.append("## Dependency updates\n\n");
            text.append("Dependabot opens one pull request a week for the Gradle dependencies, one for the frontend packages");
            text.append(railway != null ? ", one for the Railway SDK in `package.json`" : "");
            text.append(" and, with GitHub Actions, one for the Actions. ");
            text.append("When an update changes a frontend library that ktor-svelte configures, such as Lucide or DaisyUI, the build asks you to run `./gradlew svelteSync`. ");
            text.append("Check out the pull request, run it, and commit the generated files.\n\n");
        }
        if (commitCheck) {
            text.append("## Commit messages\n\n");
            text.append("Commit messages follow [Conventional Commits](https://www.conventionalcommits.org), such as `feat(orders): show the total`. `.githooks/commit-msg` rejects any other message. After cloning, turn it on once:\n\n");
            text.append("```bash\ngit config core.hooksPath .githooks\n```\n\n");
        }
        return text.toString();
    }

    private static void appendArchitecture(StringBuilder text, Hexagon hexagon, boolean auth, boolean database, boolean flatPackages) {
        Feature first = example(hexagon);
        String port = plural(first.aggregate());
        boolean examples = hexagon.first().isPresent();
        text.append("## Architecture\n\n");
        text.append("The backend is hexagonal: every feature keeps its rules in the middle and talks to Ktor").append(database ? " and the database" : "").append(" only through ports and adapters.\n\n");
        text.append("```text\n");
        text.append("app/                  the only starter: main(), Wiring.kt and the Ktor setup\n");
        text.append("kernel/               DomainException").append(auth ? ", UserId" : "").append(" and other pure building blocks, no dependencies\n");
        text.append("platform/             settings, errors").append(database ? ", the database" : "").append(" and other technical plumbing\n");
        text.append("features/\n");
        for (Feature feature : hexagon.features()) {
            text.append("  ").append(feature.name()).append("/\n");
            text.append("    domain/            module: ").append(feature.aggregate()).append(" and its rules\n");
            text.append("    application/       module: the ").append(plural(feature.aggregate())).append(" port and the use cases Create").append(feature.aggregate()).append(" and List").append(plural(feature.aggregate())).append("\n");
            text.append("    adapters/          module: routes and DTOs in web, InMemory").append(plural(feature.aggregate())).append(database ? " and Exposed" + plural(feature.aggregate()) : "").append(" in persistence\n");
        }
        if (auth) text.append("  auth/                domain, application and adapters modules: RegisterUser, SignIn, the Users and PasswordHasher ports\n");
        text.append("frontend/             the SvelteKit app").append(examples ? ", with a page per feature" : "").append("\n");
        text.append("```\n\n");
        text.append("Each feature is three Gradle modules, and each module only has the one below it on its classpath:\n\n");
        text.append("| Module | Holds | May use |\n|---|---|---|\n");
        text.append("| `domain` | Aggregates, value objects and their rules | `kernel` |\n");
        text.append("| `application` | Use cases, one class each with `operator fun invoke`, and the ports they need | `domain`, `kernel` |\n");
        text.append("| `adapters` | Routes, DTOs, database code and clients that plug Ktor").append(database ? " and Exposed" : "").append(" into the ports | everything in its own feature, `platform` |\n");
        text.append("| `app` | `Wiring.kt`, which picks an adapter for every port and builds the use cases | every module |\n\n");
        if (examples) text.append("A request to `POST /api/").append(first.name()).append("` reaches `").append(decapitalize(first.name())).append("Routes` in the `web` package of `adapters`, which calls the `Create").append(first.aggregate()).append("` use case. ");
        if (examples) text.append("The use case builds a `").append(first.aggregate()).append("`, which checks its own rules and throws `DomainException` when one is broken, and saves it through the `").append(port).append("` port. ");
        text.append("`platform` answers each kind of `DomainException` with its status: `Invalid` with 422, `NotFound` with 404, `Conflict` with 409 and `Forbidden` with 403, so the domain never knows about HTTP. ");
        text.append("Values with rules of their own, such as `").append(first.aggregate()).append("Name`, are value classes that check themselves when they are created.\n\n");
        if (auth) {
            text.append(examples ? "Every `" + first.aggregate() + "`" : "Feature data").append(" belongs to the user who created it. Its routes sit in `authenticate(SESSION)`, the use cases take the `UserId` from `call.userId()`, and the port only returns what that owner has. ");
            text.append("`platform` owns the session, so features never depend on the `auth` feature: `auth` only starts and ends sessions.\n\n");
        }
        text.append("Settings are read once at start by `platform/Settings.kt`, with ktor-svelte's `environment { }`. A missing or wrong variable stops the app with a list of everything to fix, and `app` hands each module the settings it needs.\n\n");
        text.append("Features never depend on each other. When one needs something from another, give it a port of its own and let `Wiring.kt` plug in an adapter that calls the other feature's use case. ");
        text.append("`app/src/test/kotlin/.../ArchitectureTest.kt` checks these rules with [Konsist](https://docs.konsist.lemonappdev.com) on every `./gradlew check`.\n\n");
        text.append("### Add a feature\n\n");
        if (examples) text.append("1. Copy `features/").append(first.name()).append("` to `features/<name>` and rename the packages, the classes and the `projects.features.").append(accessor(first.name())).append("` accessors in its three build files.\n");
        else text.append("1. Create `features/<name>/domain`, `application` and `adapters`. Their build files apply `id(\"kotlin-conventions\")`, or `id(\"ktor-routes-conventions\")` for `adapters`, and depend on `projects.kernel`, then `projects.features.<name>.domain`, then `projects.features.<name>.application` and `projects.platform`.\n");
        text.append("2. Add `include(\":features:<name>:domain\", \":features:<name>:application\", \":features:<name>:adapters\")` to `settings.gradle.kts`.\n");
        text.append("3. Add `implementation(projects.features.<name>.adapters)` to `app/build.gradle.kts`.\n");
        text.append("4. Build its use cases in `Wiring.kt` and add its routes in `Application.kt`.\n\n");
        appendTesting(text, first, port, database);
        text.append("Modules depend on each other through type-safe accessors such as `projects.platform`, and on libraries through `gradle/libs.versions.toml`.\n\n");
        if (flatPackages) {
            text.append("Kotlin files sit directly in each module's `src/main/kotlin`, without package folders. The `kotlin-conventions` plugin in `build-logic` sets the package prefix of each module from its path, such as `features:notes:domain`, with the `idea-ext` plugin, so IntelliJ creates new files in the right package. Reload the Gradle project if IntelliJ does not pick it up.\n\n");
        }
    }

    private static void appendTesting(StringBuilder text, Feature first, String port, boolean database) {
        text.append("Use cases are tested against the in-memory adapters, as `Create").append(first.aggregate()).append("Test` shows, and `ApplicationTest` drives the whole app through `Wiring.inMemory()`. ");
        text.append("`").append(port).append("Contract` holds the tests every adapter of the port must pass: `InMemory").append(port).append("Test` runs them");
        text.append(database ? ", and `Exposed" + port + "Test` runs them against Postgres in [Testcontainers](https://testcontainers.com), which skips them when Docker is not running" : "").append(". ");
    }

    private static void appendLayers(StringBuilder text, Hexagon hexagon, boolean auth, boolean database, boolean flatPackages) {
        Feature first = example(hexagon);
        String port = plural(first.aggregate());
        boolean examples = hexagon.first().isPresent();
        text.append("## Architecture\n\n");
        text.append("The backend is hexagonal, in five Gradle modules: the rules sit in the middle and talk to Ktor").append(database ? " and the database" : "").append(" only through ports and adapters.\n\n");
        text.append("```text\n");
        text.append("bootstrap/        the only starter: main(), Settings.kt, Wiring.kt and the Ktor setup\n");
        text.append("api/              routes and DTOs, error handling").append(auth ? " and sessions" : "").append("\n");
        text.append("app/              use cases\n");
        text.append("infrastructure/   adapters behind the ports").append(database ? ", tables and the database" : "").append("\n");
        text.append("domain/           entities, value objects, ports and DomainException").append(auth ? ", UserId" : "").append("\n");
        text.append("frontend/         the SvelteKit app").append(examples ? ", with a page per feature" : "").append("\n");
        text.append("```\n\n");
        text.append("Each module only has the ones it may use on its classpath, so a wrong import does not compile:\n\n");
        text.append("| Module | Holds | May use |\n|---|---|---|\n");
        text.append("| `domain` | Entities, value objects and their rules, and the ports: interfaces such as `").append(port).append("` | nothing |\n");
        text.append("| `app` | Use cases, one class each with `operator fun invoke` | `domain` |\n");
        text.append("| `api` | Routes and `@Serializable` DTOs that call the use cases | `app`, `domain` |\n");
        text.append("| `infrastructure` | `InMemory").append(database ? " and `Exposed`" : "").append(" implementations of the ports | `domain` |\n");
        text.append("| `bootstrap` | `main()`, the settings and `Wiring.kt`, which picks an adapter for every port and builds the use cases | every module |\n\n");
        text.append("Inside each module, code is grouped by feature: ");
        if (examples) {
            text.append(hexagon.features().stream().map(feature -> "`" + feature.name() + "`").collect(Collectors.joining(", ")));
            text.append(auth ? " and `auth`" : "").append(" are packages in every module.\n\n");
            text.append("A request to `POST /api/").append(first.name()).append("` reaches `").append(decapitalize(first.name())).append("Routes` in `api`, which calls the `Create").append(first.aggregate()).append("` use case in `app`. ");
            text.append("The use case builds a `").append(first.aggregate()).append("`, which checks its own rules and throws `DomainException` when one is broken, and saves it through the `").append(port).append("` port, which `infrastructure` implements. ");
        } else {
            text.append(auth ? "`auth` is a package in every module, and each new feature gets one too.\n\n" : "each new feature gets a package of its name in every module.\n\n");
        }
        text.append("`api` answers each kind of `DomainException` with its status: `Invalid` with 422, `NotFound` with 404, `Conflict` with 409 and `Forbidden` with 403, so the domain never knows about HTTP.\n\n");
        if (auth) {
            text.append("Data belongs to the user who created it: routes sit in `authenticate(SESSION)`, use cases take the `UserId` from `call.userId()`, and ports only return what that owner has. `api` owns the session.\n\n");
        }
        text.append("Settings are read once at start by `bootstrap/Settings.kt`, with ktor-svelte's `environment { }`. A missing or wrong variable stops the app with a list of everything to fix, and `bootstrap` hands each module the settings it needs.\n\n");
        text.append("Features never import each other's packages. When one needs something from another, give it a port of its own and let `Wiring.kt` plug in an adapter that calls the other feature's use case. ");
        text.append("`bootstrap/src/test/kotlin/.../ArchitectureTest.kt` checks these rules with [Konsist](https://docs.konsist.lemonappdev.com) on every `./gradlew check`.\n\n");
        text.append("### Add a feature\n\n");
        text.append("1. Add the entity and its port to a new package in `domain`, such as `domain/").append(first.name()).append("`.\n");
        text.append("2. Add the use cases to the same package in `app`, and the routes and DTOs to the same package in `api`.\n");
        text.append("3. Implement the port in the same package in `infrastructure`").append(examples ? ", as `InMemory" + port + "` does" : "").append(".\n");
        text.append("4. Build its use cases in `Wiring.kt` and add its routes in `Application.kt`.\n\n");
        if (examples) appendTesting(text, first, port, database);
        else text.append("Test use cases against the in-memory adapters, and let every adapter of a port pass the same contract test. `ApplicationTest` drives the whole app through `Wiring.inMemory()`. ");
        text.append("Modules depend on each other through type-safe accessors such as `projects.domain`, and on libraries through `gradle/libs.versions.toml`.\n\n");
        if (flatPackages) {
            text.append("Kotlin files sit directly in each module's `src/main/kotlin`, without package folders. The `kotlin-conventions` plugin in `build-logic` sets the package prefix of each module, such as `domain`, with the `idea-ext` plugin, so IntelliJ creates new files in the right package. Reload the Gradle project if IntelliJ does not pick it up.\n\n");
        }
    }

    private static void appendRailwayGuide(StringBuilder text, String name, boolean auth, boolean database, Railway railway) {
        text.append("## Deploy to Railway\n\n");
        text.append("The app runs on [Railway](https://railway.com), and its infrastructure is code.\n\n");
        text.append("| File | What it does |\n|---|---|\n");
        text.append("| `.railway/railway.ts` | The Railway project: the `").append(name).append("` service built from the `Dockerfile`, with the health check `/_ktor-svelte/health`");
        text.append(database ? ", and the `postgres` database whose `DATABASE_URL` the app reads" : "").append(" |\n");
        text.append("| `package.json` | Pins `railway`, the SDK that `railway.ts` imports. Railway's CLI and its GitHub Action read it from the project root |\n");
        text.append("| `.github/workflows/deploy.yml` | Builds and deploys with `railway up` on ").append(railway.trigger()).append(", or by hand from the Actions tab |\n");
        text.append("| `.github/workflows/railway-config.yml` | Comments a plan on every pull request that changes `.railway/` or `package.json`, and applies exactly that plan when it merges |\n\n");
        text.append("### Set it up once\n\n");
        text.append("You need Node 22 or newer and the [Railway CLI](https://docs.railway.com/cli) 5.42 or newer.\n\n");
        text.append("```bash\n");
        text.append("npm install --global @railway/cli\n");
        text.append("railway login\n");
        text.append("railway init --name ").append(name).append("\n");
        text.append("npm install\n");
        text.append("railway config plan\n");
        text.append("railway config apply\n");
        if (auth) text.append("railway variables --service ").append(name).append(" --set \"SESSION_SECRET=$(openssl rand -hex 32)\"\n");
        text.append("railway up --service ").append(name).append("\n");
        text.append("railway domain --service ").append(name).append("\n");
        text.append("```\n\n");
        text.append("1. `railway init` creates an empty project and links this folder to it.\n");
        text.append("2. `npm install` installs the Railway SDK from `package.json`. `railway config` needs it to read `railway.ts`.\n");
        text.append("3. `railway config plan` shows what will be created, and `railway config apply` creates it: the service").append(database ? " and the database" : "").append(".\n");
        if (auth) text.append("4. The session secret is set once by hand. `preserve()` in `railway.ts` keeps it from then on, so no secret is ever written to a file.\n");
        text.append(auth ? "5. " : "4. ").append("`railway up` builds the `Dockerfile` and deploys the first version, and `railway domain` gives it a public `*.up.railway.app` address.\n");
        text.append(auth ? "6. " : "5. ").append("For GitHub Actions, create a project token for the `production` environment under Project Settings, Tokens, and save it as the `RAILWAY_TOKEN` repository secret under Settings, Secrets and variables, Actions. A project token only reaches this project. Do not use an account token there.\n\n");
        text.append("### Every day\n\n");
        text.append("- Merge to deploy: `deploy.yml` runs on ").append(railway.trigger()).append(".\n");
        text.append("- Change services, the database, replicas, domains or variables in `.railway/railway.ts`, in a pull request. The plan comment shows what changes, and merging applies it. Never change them in the Railway dashboard, because the next apply would undo it.\n");
        text.append("- Set secrets with `railway variables --set` and refer to them with `preserve()` in `railway.ts`.\n");
        text.append("- Follow the app with `railway logs --service ").append(name).append("`.\n\n");
        text.append("### When something goes wrong\n\n");
        text.append("| Symptom | Cause |\n|---|---|\n");
        text.append("| The deploy waits and then fails its health check | The app did not answer on `/_ktor-svelte/health`. It listens on the `PORT` that Railway sets, so check `railway logs` for a crash at start").append(database ? ", such as a database it cannot reach" : "").append(" |\n");
        text.append("| `railway config` cannot find the configuration | Run it from the project root, after `npm install` |\n");
        text.append("| The plan comment is missing | The pull request came from a fork, or `RAILWAY_TOKEN` is not set |\n");
        text.append("| `deploy.yml` fails with an authorization error | `RAILWAY_TOKEN` is an account token, or belongs to another project or environment |\n");
        if (database) text.append("| The app cannot connect to Postgres | `DATABASE_URL` must come from `db.env.DATABASE_URL` in `railway.ts`. `Database.kt` reads Railway's `postgresql://` URL as it is |\n");
        text.append("\n");
    }

    private static void writeDocker(Path directory, String manager, Hexagon modules) throws IOException {
        String install = manager.equals("npm") ? "" : "RUN npm install -g " + manager + "\n";
        Files.writeString(directory.resolve("Dockerfile"), DOCKERFILE.replace("__INSTALL_MANAGER__\n", install).replace("__JARS__", modules != null ? modules.starter() + "/build/libs" : "build/libs"));
        Files.writeString(directory.resolve(".dockerignore"), DOCKERIGNORE);
    }

    private static void writeWorkflow(Path directory, String manager) throws IOException {
        String setup = manager.equals("bun")
            ? "      - uses: oven-sh/setup-bun@0c5077e51419868618aeaa5fe8019c62421857d6\n"
            : "      - uses: actions/setup-node@949feb2413d6458794dcd2491c4babbbce0c15c1\n        with:\n          node-version: 24\n"
                + (manager.equals("npm") ? "" : "      - run: npm install -g " + manager + "\n");
        Files.createDirectories(directory.resolve(".github/workflows"));
        Files.writeString(directory.resolve(".github/workflows/ci.yml"), WORKFLOW.replace("__SETUP_MANAGER__\n", setup));
    }

    private static void writeFrontendLinting(Path directory, boolean generatedFiles) throws IOException {
        Path frontend = directory.resolve("frontend");
        String rulesImport = generatedFiles ? "import ktorSvelte from './src/lib/ktor-svelte/eslint.js';\n" : "";
        String rules = generatedFiles ? "    ...ktorSvelte.configs.recommended,\n" : "";
        Files.writeString(
            frontend.resolve("eslint.config.js"),
            ESLINT_CONFIG.replace("__KTOR_SVELTE_IMPORT__\n", rulesImport).replace("__KTOR_SVELTE_RULES__\n", rules));
        Files.writeString(frontend.resolve(".prettierrc"), PRETTIER_CONFIG);
        Files.writeString(frontend.resolve(".prettierignore"), PRETTIER_IGNORE);
        Path manifest = frontend.resolve("package.json");
        String json = Files.readString(manifest);
        int scriptsAt = json.indexOf("\"scripts\"");
        String indent = json.substring(json.lastIndexOf('\n', scriptsAt) + 1, scriptsAt).repeat(2);
        String scripts = "\"scripts\": {\n" + indent + "\"lint\": \"prettier --check . && eslint .\",\n" + indent + "\"format\": \"prettier --write .\",\n";
        String dependencies = "\"devDependencies\": {\n" + LINT_PACKAGES.stream().map(entry -> indent + "\"" + entry + "\",\n").collect(Collectors.joining());
        Files.writeString(manifest, json.replace("\"scripts\": {\n", scripts).replace("\"devDependencies\": {\n", dependencies));
    }

    private static void writeFeaturePages(Path directory, Hexagon hexagon, boolean daisy, boolean tailwind, boolean generateTs, boolean auth, boolean i18n)
        throws IOException {
        String imports = !auth ? "" : "    import { goto } from '$app/navigation';\n    import { currentUser } from '#lib/auth.ts';\n"
            + (i18n ? "    import { localizeHref as link } from '#i18n';\n" : "");
        String link = auth && !i18n ? "\n    const link = (path: string) => path;\n" : "";
        String mount = !auth ? "    onMount(load);\n" : "    onMount(async () => {\n        if (!(await currentUser())) {\n            await goto(link('/login'));\n            return;\n        }\n        await load();\n    });\n";
        for (Feature feature : hexagon.features()) {
            Path page = directory.resolve("frontend/src/routes").resolve(feature.name()).resolve("+page.svelte");
            Files.createDirectories(page.getParent());
            String title = Character.toUpperCase(feature.name().charAt(0)) + feature.name().substring(1);
            String script = (generateTs ? FEATURE_PAGE_TYPED : FEATURE_PAGE_FETCH)
                .replace("__FEATURE__", feature.name())
                .replace("    import { onMount } from 'svelte';\n", "    import { onMount } from 'svelte';\n" + imports)
                .replace("    let items", link + "    let items")
                .replace("    onMount(load);\n", mount);
            Files.writeString(page, script + FEATURE_PAGE_MARKUP
                .replace("__TITLE__", title)
                .replace("__AGGREGATE__", feature.aggregate())
                .replace("__MAIN__", tailwind ? " class=\"mx-auto flex max-w-2xl flex-col gap-4 p-8\"" : "")
                .replace("__HEADING__", tailwind ? " class=\"text-2xl font-bold\"" : "")
                .replace("__FORM__", tailwind ? " class=\"flex gap-2\"" : "")
                .replace("__INPUT__", daisy ? " class=\"input w-full\"" : "")
                .replace("__BUTTON__", daisy ? " class=\"btn btn-primary\"" : "")
                .replace("__LIST__", daisy ? " class=\"list bg-base-100 rounded-box\"" : tailwind ? " class=\"flex flex-col gap-1\"" : "")
                .replace("__ITEM__", daisy ? " class=\"list-row\"" : ""));
        }
    }

    private static void writeAuthPages(Path directory, boolean daisy, boolean tailwind, boolean i18n) throws IOException {
        Path routes = directory.resolve("frontend/src/routes");
        Files.createDirectories(routes.resolve("login"));
        Files.createDirectories(routes.resolve("account"));
        Files.createDirectories(directory.resolve("frontend/src/lib"));
        Files.writeString(directory.resolve("frontend/src/lib/auth.ts"), AUTH_TS);
        String link = i18n ? "    import { localizeHref as link } from '#i18n';\n" : "    const link = (path: string) => path;\n";
        String main = tailwind ? " class=\"mx-auto flex max-w-sm flex-col gap-4 p-8\"" : "";
        String title = tailwind ? " class=\"text-2xl font-bold\"" : "";
        String form = tailwind ? " class=\"flex flex-col gap-2\"" : "";
        String input = daisy ? " class=\"input w-full\"" : "";
        String primary = daisy ? " class=\"btn btn-primary\"" : "";
        String secondary = daisy ? " class=\"btn\"" : "";
        Files.writeString(
            routes.resolve("login/+page.svelte"),
            LOGIN_PAGE.replace("__LINK__\n", link).replace("__MAIN__", main).replace("__TITLE__", title).replace("__FORM__", form)
                .replace("__INPUT__", input).replace("__PRIMARY__", primary).replace("__SECONDARY__", secondary)
        );
        Files.writeString(
            routes.resolve("account/+page.svelte"),
            ACCOUNT_PAGE.replace("__LINK__\n", link).replace("__MAIN__", main).replace("__TITLE__", title).replace("__PRIMARY__", primary)
        );
    }

    private static String buildScript(
        String packageName,
        boolean auth,
        boolean database,
        boolean flyway,
        boolean flatPackages,
        boolean conventions,
        boolean tailwind,
        boolean daisy,
        boolean lucide,
        boolean i18n,
        List<String> locales,
        String strategy,
        boolean releasePlease,
        boolean agents
    ) {
        String libraries = svelteLibraries(tailwind, daisy, lucide, i18n, locales, strategy);
        StringBuilder imports = new StringBuilder();
        if (daisy) imports.append("import io.github.nijasc.ktor.svelte.gradle.DaisyTheme\n");
        if (i18n) imports.append("import io.github.nijasc.ktor.svelte.gradle.LocaleStrategy\n");
        if (flatPackages) imports.append("import org.jetbrains.gradle.ext.packagePrefix\nimport org.jetbrains.gradle.ext.settings\n");
        if (imports.length() > 0) imports.append("\n");
        StringBuilder svelte = new StringBuilder();
        if (!agents) svelte.append("    agentsGuide = false\n");
        if (!libraries.isEmpty()) svelte.append("    libraries {\n").append(libraries).append("    }\n");
        if (flyway) svelte.append("    utils {\n        flyway()\n    }\n");
        String librariesBlock = svelte.length() == 0 ? "" : "svelte {\n" + svelte + "}\n\n";
        StringBuilder dependencies = new StringBuilder();
        dependencies.append("    implementation(libs.ktor.server.netty)\n    implementation(libs.ktor.server.status.pages)\n");
        if (auth) dependencies.append("    implementation(libs.ktor.server.auth)\n    implementation(libs.ktor.server.sessions)\n");
        if (database) dependencies.append("    implementation(libs.exposed.jdbc)\n    implementation(libs.hikari)\n    implementation(libs.postgresql)\n");
        if (flyway) dependencies.append("    implementation(libs.flyway.core)\n    runtimeOnly(libs.flyway.postgresql)\n");
        dependencies.append("    implementation(libs.logback)\n");
        return imports
            + "plugins {\n"
            + (conventions
                ? "    id(\"kotlin-conventions\")\n"
                : "    alias(libs.plugins.kotlin.jvm)\n    alias(libs.plugins.kotlin.serialization)\n    alias(libs.plugins.ktlint)\n")
            + "    alias(libs.plugins.ktor)\n"
            + "    application\n"
            + (flatPackages ? "    idea\n    alias(libs.plugins.idea.ext)\n" : "")
            + "    alias(libs.plugins.ktor.svelte)\n"
            + "}\n\n"
            + "group = \"" + packageName + "\"\n"
            + (releasePlease
                ? "version = file(\"version.txt\").readText().trim()\n\n"
                : "version = \"0.1.0\"\n\n")
            + "application {\n    mainClass = \"" + packageName + ".ApplicationKt\"\n}\n\n"
            + OPEN_API_BLOCK + "\n"
            + (conventions ? "" : "ktlint {\n    filter {\n        exclude { it.file.invariantSeparatorsPath.contains(\"/build/\") }\n    }\n}\n\n")
            + (flatPackages ? "idea {\n    module {\n        settings {\n            packagePrefix[\"src/main/kotlin\"] = \"" + packageName + "\"\n        }\n    }\n}\n\n" : "")
            + (flyway ? "tasks.shadowJar {\n    mergeServiceFiles()\n}\n\n" : "")
            + librariesBlock
            + "dependencies {\n"
            + dependencies
            + "}\n";
    }

    private static String svelteLibraries(boolean tailwind, boolean daisy, boolean lucide, boolean i18n, List<String> locales, String strategy) {
        StringBuilder libraries = new StringBuilder();
        if (tailwind && !daisy) libraries.append("        tailwind {\n            typography()\n        }\n");
        if (daisy) {
            libraries.append("        tailwind {\n            typography()\n        }\n");
            libraries.append("        daisyUi {\n            themes(DaisyTheme.ShadcnLight, DaisyTheme.ShadcnDark)\n");
            libraries.append("            defaultTheme(DaisyTheme.ShadcnLight)\n            prefersDark(DaisyTheme.ShadcnDark)\n        }\n");
        }
        if (lucide) libraries.append("        lucide()\n");
        if (i18n) {
            String quoted = locales.stream().map(locale -> "\"" + locale + "\"").collect(Collectors.joining(", "));
            libraries.append("        i18n {\n            locales(").append(quoted).append(")\n");
            libraries.append("            defaultLocale = \"").append(locales.get(0)).append("\"\n");
            libraries.append("            strategy = LocaleStrategy.").append(strategy).append("\n        }\n");
        }
        return libraries.toString();
    }

    private static String application(String packageName, boolean generateTs, boolean auth, boolean database, boolean healthEndpoint) {
        String generate = generateTs ? "        generateTs = true\n" : "";
        List<String> imports = new ArrayList<>(List.of(
            "io.github.nijasc.ktor.svelte.Svelte",
            "io.ktor.server.application.Application",
            "io.ktor.server.application.install",
            "io.ktor.server.engine.embeddedServer",
            "io.ktor.server.netty.Netty",
            "io.ktor.server.response.respond",
            "io.ktor.server.routing.get",
            "io.ktor.server.routing.routing",
            "kotlinx.serialization.Serializable"));
        return kotlinFile(packageName, imports, "")
            + "@Serializable\ndata class Greeting(\n    val message: String,\n)\n\n"
            + "fun main() {\n"
            + "    val port = env(\"PORT\")?.toInt() ?: 8080\n"
            + "    embeddedServer(Netty, port = port, module = Application::module).start(wait = true)\n"
            + "}\n\n"
            + "fun Application.module() {\n"
            + "    install(Svelte) {\n"
            + generate
            + (healthEndpoint ? "        healthEndpoint = true\n" : "")
            + "        transport {\n            json()\n            compression()\n        }\n"
            + "    }\n"
            + "    configureErrors()\n"
            + (database ? "    configureDatabase()\n" : "")
            + (auth ? "    configureAuth()\n" : "")
            + "\n"
            + "    routing {\n"
            + "        get(\"/api/hello\") {\n"
            + "            call.respond(Greeting(\"Hello from Ktor\"))\n"
            + "        }\n"
            + (database ? "        databaseRoutes()\n" : "")
            + (auth ? "        authRoutes(" + (database ? "DatabaseUserStore()" : "MemoryUserStore()") + ")\n" : "")
            + "    }\n"
            + "}\n";
    }

    private static void writeMessages(Path directory, List<String> locales) throws IOException {
        Path messages = directory.resolve("frontend/messages");
        Files.createDirectories(messages);
        for (String locale : locales) {
            Files.writeString(messages.resolve(locale + ".json"), "{\n  \"welcome\": \"Welcome to your app ({language})\"\n}\n");
        }
    }

    private static String startPage(
        boolean daisy, boolean tailwind, boolean lucide, boolean i18n, boolean auth, boolean generateTs, boolean database, Hexagon hexagon) {
        StringBuilder script = new StringBuilder();
        if (lucide) script.append("    import Icon from '#icon';\n");
        if (i18n) script.append(auth || (hexagon != null && hexagon.first().isPresent()) ? "    import { getLocale, localizeHref, m } from '#i18n';\n" : "    import { getLocale, m } from '#i18n';\n");
        if (script.length() > 0) script.append("\n");
        script.append("    const docs = 'https://nijasc.github.io/ktor-svelte';\n");
        String signIn = !auth ? "" : "    <a" + (daisy ? " class=\"btn mt-4\"" : "") + " href=" + (i18n ? "{localizeHref('/login')}" : "\"/login\"") + ">Sign in</a>\n";
        String title = i18n ? "{m.welcome({ language: getLocale() })}" : "Welcome to your app";
        String icon = lucide ? "<Icon name=\"Rocket\" /> " : "";
        String titleClass = tailwind ? " class=\"flex items-center gap-2 text-3xl font-bold\"" : "";
        String mainClass = tailwind ? " class=\"mx-auto max-w-2xl p-8\"" : "";
        String button = daisy ? " class=\"btn btn-primary mt-4\"" : "";
        String heading = tailwind ? " class=\"mt-8 text-xl font-semibold\"" : "";
        String list = tailwind ? " class=\"mt-2 list-disc pl-6\"" : "";
        String link = daisy ? " class=\"link\"" : "";
        List<String> setUp = new ArrayList<>();
        String api = hexagon == null ? "/api/hello" : hexagon.first().map(feature -> "/api/" + feature.name()).orElse("/api");
        if (hexagon == null) setUp.add("<code>/api/hello</code> answers from Kotlin, in <code>Application.kt</code>");
        else if (hexagon.layered()) setUp.add("<code>bootstrap</code> starts Ktor and wires every feature in <code>Wiring.kt</code>, <code>api</code> holds the routes, <code>app</code> the use cases, <code>infrastructure</code> the adapters and <code>domain</code> the model");
        else setUp.add("<code>app</code> starts Ktor and wires every feature in <code>Wiring.kt</code>, and <code>platform</code> holds settings, errors" + (database ? " and the database" : ""));
        if (generateTs) setUp.add(docsLink(link, "features/typescript", "A typed client") + " in <code>src/lib/api</code>");
        if (daisy) setUp.add(docsLink(link, "features/frontend-libraries#daisyui", "DaisyUI") + ", themed from Gradle");
        if (tailwind && !daisy) setUp.add(docsLink(link, "features/frontend-libraries#tailwind", "Tailwind") + ", set up from Gradle");
        if (lucide) setUp.add(docsLink(link, "features/frontend-libraries#lucide", "Lucide icons") + ", typed on both sides");
        if (i18n) setUp.add(docsLink(link, "features/frontend-libraries#i18n", "Messages") + " in <code>messages</code>");
        if (auth) setUp.add(docsLink(link, "features/auth", "Sign in") + " with sessions and hashed passwords");
        if (database) setUp.add("Postgres with Exposed. Start it with <code>docker compose up -d</code>");
        if (hexagon != null) {
            for (Feature feature : hexagon.features()) {
                String href = i18n ? "{localizeHref('/" + feature.name() + "')}" : "\"/" + feature.name() + "\"";
                setUp.add("The <a" + link + " href=" + href + "><code>" + feature.name() + "</code></a> feature, with <code>" + feature.aggregate() + "</code> at <code>/api/" + feature.name() + "</code>, its use cases and its adapters");
            }
            if (auth) setUp.add("The <code>auth</code> feature, with the <code>RegisterUser</code> and <code>SignIn</code> use cases");
        }
        List<String> next = new ArrayList<>();
        next.add("Add a route in Kotlin and save: the app restarts" + (generateTs ? " and the typed client follows" : ""));
        next.add("Click the API button in the corner of this page to see every call the app answers");
        next.add(docsLink(link, "guide/tutorial", "Follow the tutorial") + " to build a first feature");
        next.add("Run <code>./gradlew svelteDoctor</code> when something looks off");
        return "<script lang=\"ts\">\n" + script + "</script>\n\n"
            + "<main" + mainClass + ">\n"
            + "    <h1" + titleClass + ">" + icon + title + "</h1>\n"
            + "    <p>Edit <code>frontend/src/routes/+page.svelte</code>. Your API is at <code>" + api + "</code>.</p>\n"
            + "    <a" + button + " href={docs}>Read the docs</a>\n"
            + signIn
            + "    <h2" + heading + ">What is set up</h2>\n"
            + startPageList(list, setUp)
            + "    <h2" + heading + ">What to do next</h2>\n"
            + startPageList(list, next)
            + "</main>\n";
    }

    private static String docsLink(String link, String path, String text) {
        return "<a" + link + " href=\"{docs}/" + path + "\">" + text + "</a>";
    }

    private static String startPageList(String list, List<String> items) {
        return "    <ul" + list + ">\n"
            + items.stream().map(item -> "        <li>" + item + "</li>\n").collect(Collectors.joining())
            + "    </ul>\n";
    }

    private void gradle(Path directory, String label, String... tasks) throws Exception {
        List<String> command = new ArrayList<>();
        if (WINDOWS) {
            command.add(directory.resolve("gradlew.bat").toString());
        } else {
            command.add(directory.resolve("gradlew").toString());
        }
        command.addAll(Arrays.asList(tasks));
        command.add("--console=plain");
        ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile());
        builder.environment().put("PORT", "0");
        UI.process(
            label,
            builder,
            "Gradle failed while running " + String.join(" ", tasks) + ". The project is in " + directory + "."
                + " If the ktor-svelte plugin was not found, its release may still be waiting for approval on the Gradle Plugin Portal."
        );
    }

    private static void installPackages(Path directory, String manager) throws Exception {
        List<String> command = WINDOWS ? List.of("cmd", "/c", manager, "install") : List.of(manager, "install");
        UI.process(
            "Installing the frontend packages with " + manager,
            new ProcessBuilder(command).directory(directory.resolve("frontend").toFile()),
            manager + " install failed. The project is in " + directory + ".");
    }

    private static void initGit(Path directory, boolean commitCheck) throws Exception {
        git(directory, "init", "--quiet");
        if (commitCheck) {
            git(directory, "config", "core.hooksPath", ".githooks");
            git(directory, "add", "--chmod=+x", ".githooks/commit-msg");
        }
    }

    private static void git(Path directory, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(Arrays.asList(arguments));
        new ProcessBuilder(command)
            .directory(directory.toFile())
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
            .waitFor();
    }

    private String download(String url) throws Exception {
        HttpResponse<InputStream> response = get(url);
        try (InputStream body = response.body()) {
            return new String(body.readAllBytes());
        }
    }

    private HttpResponse<InputStream> get(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "ktor-svelte-setup").build();
        HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            response.body().close();
            throw new SetupException("Could not download " + url + " (status " + response.statusCode() + ").");
        }
        return response;
    }

    private static boolean isOnPath(String command) {
        String path = System.getenv(WINDOWS ? "Path" : "PATH");
        if (path == null) path = System.getenv("PATH");
        if (path == null) return false;
        List<String> names = WINDOWS ? List.of(command + ".exe", command + ".cmd", command + ".bat") : List.of(command);
        for (String entry : path.split(java.io.File.pathSeparator)) {
            String directory = entry.trim().replace("\"", "");
            if (directory.isEmpty()) continue;
            for (String name : names) {
                if (new java.io.File(directory, name).isFile()) return true;
            }
        }
        return false;
    }

    private static final class Versions {
        String release;
        String kotlin;
        String ktor;
        String logback;
        String ktlint;
        String exposed;
        String hikari;
        String postgresql;
        String flyway;
        String ideaExt;
        String junit;
        String coroutines;
        Path localBuild;
        Path wrapperSource;
        boolean mavenLocal;
    }

    private static final class Ui {
        private final PrintStream out = System.out;
        private final boolean live;
        private final boolean ansi;
        private final boolean color;
        private final boolean unicode;
        private final String mark;
        private final String check;
        private final String cross;
        private final String pending;
        private final String[] frames;

        Ui() {
            boolean forced = System.getenv("FORCE_COLOR") != null;
            live = interactive();
            ansi = forced || (live && ansiTerminal());
            color = forced || (ansi && System.getenv("NO_COLOR") == null);
            String encoding = System.getProperty("stdout.encoding", System.getProperty("sun.stdout.encoding", Charset.defaultCharset().name()));
            unicode = encoding.equalsIgnoreCase("UTF-8") || encoding.equalsIgnoreCase("UTF8");
            mark = unicode ? "◆" : "?";
            check = unicode ? "✔" : "+";
            cross = unicode ? "✖" : "x";
            pending = unicode ? "◇" : "-";
            frames = unicode
                ? new String[] {"⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"}
                : new String[] {"|", "/", "-", "\\"};
        }

        private static boolean interactive() {
            Console console = System.console();
            if (console == null) return false;
            try {
                return (Boolean) Console.class.getMethod("isTerminal").invoke(console);
            } catch (ReflectiveOperationException failure) {
                return true;
            }
        }

        private static boolean ansiTerminal() {
            String term = System.getenv("TERM");
            if ("dumb".equals(term)) return false;
            if (!WINDOWS) return true;
            return term != null
                || System.getenv("WT_SESSION") != null
                || System.getenv("TERM_PROGRAM") != null
                || System.getenv("ANSICON") != null
                || "ON".equalsIgnoreCase(System.getenv("ConEmuANSI"));
        }

        private String paint(String codes, String text) {
            return color ? "\033[" + codes + "m" + text + "\033[0m" : text;
        }

        String bold(String text) {
            return paint("1", text);
        }

        String dim(String text) {
            return paint("2", text);
        }

        String accent(String text) {
            return paint("38;5;99", text);
        }

        String cyan(String text) {
            return paint("36", text);
        }

        String green(String text) {
            return paint("32", text);
        }

        String yellow(String text) {
            return paint("33", text);
        }

        String red(String text) {
            return paint("31", text);
        }

        void banner() {
            out.println();
            String badge = color ? "\033[48;5;99;97;1m ktor-svelte \033[0m" : "ktor-svelte";
            out.println("  " + badge + "  " + dim("one app, one JAR, one port"));
        }

        void section(String title) {
            out.println();
            out.println("  " + bold(accent(title)));
        }

        String question(String question, String fallback) {
            return "  " + cyan(mark) + " " + bold(question) + " " + dim("(" + fallback + ")") + " ";
        }

        void choices(String question, List<String> options, int fallback) {
            out.println("  " + cyan(mark) + " " + bold(question));
            for (int index = 0; index < options.size(); index++) {
                out.println("      " + dim(String.valueOf(index + 1)) + "  " + options.get(index) + (index == fallback ? dim("  default") : ""));
            }
        }

        void hint(String text) {
            out.println("    " + yellow(text));
        }

        void answered(String question, String value, int linesToReplace) {
            if (ansi && linesToReplace > 0) out.print("\033[" + linesToReplace + "A\r\033[J");
            String label = question.endsWith("?") ? question.substring(0, question.length() - 1) : question;
            out.println("  " + green(check) + " " + label + dim(" : ") + cyan(value));
        }

        String menu(String question, List<String> options, Keys keys, int initial) throws IOException {
            String keysHint = unicode ? "↑ ↓ and Enter" : "up, down and Enter";
            out.println("  " + cyan(mark) + " " + bold(question) + " " + dim("(" + keysHint + ")"));
            int[] selected = {initial};
            drawOptions(options, selected[0]);
            return keys.raw(() -> {
                while (true) {
                    String key = keys.key();
                    int count = options.size();
                    if (key.equals("enter") || key.equals("space")) return options.get(selected[0]);
                    if (key.equals("up") || key.equals("k")) selected[0] = (selected[0] + count - 1) % count;
                    else if (key.equals("down") || key.equals("j") || key.equals("tab")) selected[0] = (selected[0] + 1) % count;
                    else if (key.length() == 1 && Character.isDigit(key.charAt(0))) {
                        int number = key.charAt(0) - '0';
                        if (number >= 1 && number <= count) selected[0] = number - 1;
                    } else continue;
                    out.print("\033[" + count + "A");
                    drawOptions(options, selected[0]);
                }
            });
        }

        private void drawOptions(List<String> options, int selected) {
            String pointer = unicode ? "❯" : ">";
            for (int index = 0; index < options.size(); index++) {
                String line = index == selected ? "    " + cyan(pointer) + " " + bold(options.get(index)) : "      " + dim(options.get(index));
                out.print("\r\033[2K" + line + "\n");
            }
            out.flush();
        }

        boolean toggle(String question, boolean fallback, Keys keys) throws IOException {
            boolean[] value = {fallback};
            drawToggle(question, value[0]);
            boolean picked = keys.raw(() -> {
                while (true) {
                    String key = keys.key();
                    if (key.equals("y")) return true;
                    if (key.equals("n")) return false;
                    if (key.equals("enter")) return value[0];
                    if (List.of("left", "right", "space", "tab", "h", "l").contains(key)) {
                        value[0] = !value[0];
                        drawToggle(question, value[0]);
                    }
                }
            });
            out.println();
            return picked;
        }

        private void drawToggle(String question, boolean yes) {
            String on = unicode ? "●" : "(*)";
            String off = unicode ? "○" : "( )";
            String choices = yes
                ? cyan(on + " " + bold("Yes")) + "  " + dim(off + " No")
                : dim(off + " Yes") + "  " + cyan(on + " " + bold("No"));
            out.print("\r\033[2K  " + cyan(mark) + " " + bold(question) + "  " + choices);
            out.flush();
        }

        void item(String text) {
            out.println("  " + accent(pending) + " " + text);
        }

        void tree(Path root, String name) throws IOException {
            out.println("    " + bold(name + "/"));
            branch(root, 1);
        }

        private void branch(Path folder, int depth) throws IOException {
            List<Path> entries;
            try (var listed = Files.list(folder)) {
                entries = listed
                    .sorted(java.util.Comparator.comparing((Path path) -> !Files.isDirectory(path)).thenComparing(path -> path.getFileName().toString()))
                    .collect(Collectors.toList());
            }
            for (Path entry : entries) {
                if (!Files.isDirectory(entry)) {
                    out.println("    " + "  ".repeat(depth) + entry.getFileName());
                    continue;
                }
                StringBuilder label = new StringBuilder(entry.getFileName() + "/");
                Path inner = entry;
                Optional<Path> only = onlyFolder(inner);
                while (only.isPresent()) {
                    inner = only.get();
                    label.append(inner.getFileName()).append('/');
                    only = onlyFolder(inner);
                }
                out.println("    " + "  ".repeat(depth) + accent(label.toString()));
                branch(inner, depth + 1);
            }
        }

        private static Optional<Path> onlyFolder(Path folder) throws IOException {
            try (var listed = Files.list(folder)) {
                List<Path> children = listed.collect(Collectors.toList());
                return children.size() == 1 && Files.isDirectory(children.get(0)) ? Optional.of(children.get(0)) : Optional.empty();
            }
        }

        void finishDryRun(String name) {
            out.println();
            out.println("  " + green(check) + " " + bold("Nothing was written") + dim(" (dry run)"));
            out.println("  " + dim("Run the same command without --dry-run to create " + name + "."));
            out.println();
        }

        void warn(String text) {
            out.println("    " + yellow(text));
        }

        void note(String text) {
            out.println("    " + dim(text));
        }

        <T> T step(String label, Callable<T> work) throws Exception {
            long started = System.nanoTime();
            Thread spinner = null;
            if (ansi) {
                spinner = new Thread(() -> {
                    int frame = 0;
                    while (!Thread.currentThread().isInterrupted()) {
                        out.print("\r\033[2K  " + accent(frames[frame++ % frames.length]) + " " + label + "  " + dim(elapsed(System.nanoTime() - started)));
                        out.flush();
                        try {
                            Thread.sleep(80);
                        } catch (InterruptedException stop) {
                            return;
                        }
                    }
                });
                spinner.setDaemon(true);
                spinner.start();
            } else {
                out.println("  " + pending + " " + label + "...");
            }
            try {
                T result = work.call();
                stop(spinner);
                finish(green(check), label, started);
                return result;
            } catch (Exception failure) {
                stop(spinner);
                finish(red(cross), label, started);
                throw failure;
            }
        }

        void process(String label, ProcessBuilder builder, String failureMessage) throws Exception {
            Path log = Files.createTempFile("ktor-svelte-setup", ".log");
            builder.redirectErrorStream(true).redirectOutput(log.toFile());
            try {
                step(label, () -> {
                    Process process = builder.start();
                    process.getOutputStream().close();
                    if (process.waitFor() != 0) throw new ProcessFailed();
                    return null;
                });
            } catch (ProcessFailed failure) {
                List<String> lines = new String(Files.readAllBytes(log), Charset.defaultCharset()).lines().collect(Collectors.toList());
                out.println();
                failureLines(lines).forEach(line -> out.println("    " + dim(line)));
                out.println();
                out.println("    " + dim("Full output: " + log));
                throw new SetupException(failureMessage);
            }
            Files.deleteIfExists(log);
        }

        private List<String> failureLines(List<String> lines) {
            if (!live) return lines;
            int firstProblem = -1;
            for (int index = 0; index < lines.size(); index++) {
                if (lines.get(index).startsWith("* What went wrong") || lines.get(index).startsWith("FAILURE:")) {
                    firstProblem = index;
                    break;
                }
            }
            int start = firstProblem >= 0 ? Math.min(firstProblem, Math.max(0, lines.size() - 30)) : Math.max(0, lines.size() - 30);
            return lines.subList(start, Math.min(lines.size(), start + 120));
        }

        private void stop(Thread spinner) throws InterruptedException {
            if (spinner == null) return;
            spinner.interrupt();
            spinner.join();
            out.print("\r\033[2K");
        }

        private void finish(String symbol, String label, long started) {
            out.println("  " + symbol + " " + label + "  " + dim(elapsed(System.nanoTime() - started)));
        }

        void diagram(List<String> lines) {
            out.println();
            out.println("  " + bold(accent("Modules")));
            lines.forEach(line -> out.println("    " + dim(line)));
        }

        void done(String name, long nanos, List<String> commands, String after) {
            out.println();
            out.println("  " + green(check) + " " + bold("Created " + name) + " " + dim("in " + elapsed(nanos)));
            out.println();
            out.println("  " + bold(accent("Next")));
            commands.forEach(command -> out.println("    " + dim("$") + " " + cyan(command)));
            out.println();
            out.println("  " + dim(after));
            out.println();
        }

        void failure(String message) {
            System.err.println();
            System.err.println("  " + red(cross + " " + message));
            System.err.println();
        }

        private static String elapsed(long nanos) {
            long tenths = nanos / 100_000_000L;
            if (tenths < 600) return (tenths / 10) + "." + (tenths % 10) + "s";
            long seconds = tenths / 10;
            return (seconds / 60) + "m " + (seconds % 60) + "s";
        }
    }

    private interface KeyWork<T> {
        T run() throws IOException;
    }

    private static final class Keys {
        private Boolean available;

        boolean available() {
            if (available == null) available = !WINDOWS && UI.live && UI.ansi && stty("-g").isPresent();
            return available;
        }

        <T> T raw(KeyWork<T> work) throws IOException {
            String saved = stty("-g").orElseThrow(() -> new SetupException("Could not read the terminal settings."));
            Thread restore = new Thread(() -> stty(saved));
            Runtime.getRuntime().addShutdownHook(restore);
            stty("-icanon", "-echo", "min", "1");
            try {
                return work.run();
            } finally {
                stty(saved);
                Runtime.getRuntime().removeShutdownHook(restore);
            }
        }

        String key() throws IOException {
            int first = read();
            if (first == 27) {
                int second = read();
                if (second != '[' && second != 'O') return "other";
                return switch (read()) {
                    case 'A' -> "up";
                    case 'B' -> "down";
                    case 'C' -> "right";
                    case 'D' -> "left";
                    default -> "other";
                };
            }
            if (first == '\r' || first == '\n') return "enter";
            if (first == ' ') return "space";
            if (first == '\t') return "tab";
            return String.valueOf((char) first).toLowerCase(Locale.ROOT);
        }

        private static int read() throws IOException {
            int next = System.in.read();
            if (next < 0) throw new SetupException("Input ended before all questions were answered. Add --yes to accept the defaults.");
            return next;
        }

        private static Optional<String> stty(String... arguments) {
            List<String> command = new ArrayList<>(List.of("stty"));
            command.addAll(Arrays.asList(arguments));
            try {
                Process process = new ProcessBuilder(command)
                    .redirectInput(new java.io.File("/dev/tty"))
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
                String output = new String(process.getInputStream().readAllBytes()).trim();
                return process.waitFor() == 0 ? Optional.of(output) : Optional.empty();
            } catch (IOException | InterruptedException failure) {
                return Optional.empty();
            }
        }
    }

    private static final class ProcessFailed extends Exception {
        private static final long serialVersionUID = 1L;
    }

    private record Extras(boolean agents, Railway railway, boolean exposedTime, String license, String licenseHolder) {}

    private record Railway(String deployOn, String branch, boolean releasePlease) {
        boolean fromReleasePlease() {
            return deployOn.equals("release") && releasePlease;
        }

        String trigger() {
            return switch (deployOn) {
                case "release" -> releasePlease ? "each release that release-please creates" : "each published GitHub release";
                case "branch" -> "each push to " + branch;
                default -> "each push to main";
            };
        }
    }

    private record AgentGuide(
        String name,
        String packageName,
        String manager,
        boolean flatPackages,
        boolean generateTs,
        boolean libraryGuide,
        boolean i18n,
        boolean auth,
        boolean database,
        boolean flyway,
        Hexagon hexagon,
        boolean docker,
        boolean actions,
        boolean releasePlease,
        boolean commitCheck,
        boolean dependabot,
        Railway railway,
        boolean exposedTime
    ) {}

    private record Feature(String name, String aggregate) {}

    private record Hexagon(List<Feature> features, boolean layered) {
        String starter() {
            return layered ? "bootstrap" : "app";
        }

        List<String> modules() {
            return layered ? LAYER_MODULES : FEATURE_MODULES;
        }

        Optional<Feature> first() {
            return features.stream().findFirst();
        }
    }

    private record HexagonOptions(
        boolean generateTs,
        boolean tailwind,
        boolean daisy,
        boolean lucide,
        boolean i18n,
        List<String> locales,
        String strategy,
        boolean auth,
        boolean database,
        boolean flyway,
        boolean exposedTime,
        boolean flatPackages,
        boolean releasePlease,
        boolean agents,
        boolean healthEndpoint
    ) {}

    private static final class SetupException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        SetupException(String message) {
            super(message);
        }
    }

    private static final String KONSIST_VERSION = "0.18.1";
    private static final String COROUTINES_FALLBACK = "1.11.0";
    private static final String TESTCONTAINERS_VERSION = "2.0.5";
    private static final String MAIN = "main";
    private static final String MAIN_SNAPSHOT = "main-SNAPSHOT";
    private static final String GIT_REPOSITORY = "https://github.com/nijasc/ktor-svelte.git";

    private static final List<String> LINT_PACKAGES = List.of(
        "@eslint/js\": \"^10.0.1",
        "eslint\": \"^10.14.0",
        "eslint-config-prettier\": \"^10.1.8",
        "eslint-plugin-svelte\": \"^3.23.1",
        "globals\": \"^17.14.0",
        "prettier\": \"^3.9.10",
        "prettier-plugin-svelte\": \"^4.1.1",
        "typescript-eslint\": \"^8.72.1"
    );

    private static final String BUILD_LOGIC_SETTINGS = """
        dependencyResolutionManagement {
            repositories {
                gradlePluginPortal()
                mavenCentral()
            }
            versionCatalogs {
                create("libs") {
                    from(files("../gradle/libs.versions.toml"))
                }
            }
        }

        rootProject.name = "build-logic"
        """;

    private static final String BUILD_LOGIC_BUILD = """
        plugins {
            `kotlin-dsl`
        }

        dependencies {
            implementation(libs.kotlin.gradle.plugin)
            implementation(libs.kotlin.serialization.plugin)
            implementation(libs.ktlint.gradle.plugin)
        }
        """;

    private static final String KOTLIN_CONVENTIONS = """
        plugins {
            id("org.jetbrains.kotlin.jvm")
            id("org.jetbrains.kotlin.plugin.serialization")
            id("org.jlleitschuh.gradle.ktlint")
        }

        ktlint {
            filter {
                exclude { it.file.invariantSeparatorsPath.contains("/build/") }
            }
        }
        """;

    private static final String OPEN_API_BLOCK = """
        ktor {
            openApi {
                enabled = true
                codeInferenceEnabled = true
                onlyCommented = false
            }
        }
        """;

    private static final String DOMAIN_EXCEPTION_KT = """
        sealed class DomainException(
            override val message: String,
        ) : RuntimeException(message) {
            class Invalid(
                message: String,
            ) : DomainException(message)

            class NotFound(
                message: String,
            ) : DomainException(message)

            class Conflict(
                message: String,
            ) : DomainException(message)

            class Forbidden(
                message: String,
            ) : DomainException(message)
        }
        """;

    private static final String KERNEL_USER_ID_KT = """
        import kotlin.uuid.Uuid

        @JvmInline
        value class UserId(
            val value: Uuid,
        )
        """;

    private static final String PLATFORM_ENV_KT = """
        private val localEnv: Map<String, String> by lazy {
            generateSequence(File("").absoluteFile) { it.parentFile }
                .map { it.resolve(".env") }
                .firstOrNull { it.isFile }
                ?.readLines()
                ?.filter { "=" in it && !it.trimStart().startsWith("#") }
                ?.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
                ?.filterValues { it.isNotEmpty() }
                .orEmpty()
        }

        fun env(name: String): String? = System.getenv(name) ?: localEnv[name]
        """;

    private static final String PLATFORM_SETTINGS_KT = """
        import __DATABASE__.DatabaseSettings __IF_DB__ __IF_LAYERS__
        import __PLATFORM__.SessionSettings __IF_AUTH__ __IF_LAYERS__
        import io.github.nijasc.ktor.svelte.EnvironmentScope __IF_DB__
        import io.github.nijasc.ktor.svelte.environment
        import java.net.URI __IF_DB__
        import java.net.URLDecoder __IF_DB__

        private const val DEFAULT_PORT = 8080

        data class DatabaseSettings( __IF_DB__ __IF_FEATURES__
            val url: String, __IF_DB__ __IF_FEATURES__
            val user: String, __IF_DB__ __IF_FEATURES__
            val password: String, __IF_DB__ __IF_FEATURES__
        ) __IF_DB__ __IF_FEATURES__
        __IF_DB__ __IF_FEATURES__
        data class SessionSettings( __IF_AUTH__ __IF_FEATURES__
            val secret: String?, __IF_AUTH__ __IF_FEATURES__
            val secureCookie: Boolean, __IF_AUTH__ __IF_FEATURES__
        ) __IF_AUTH__ __IF_FEATURES__
        __IF_AUTH__ __IF_FEATURES__
        data class Settings(
            val port: Int,
            val database: DatabaseSettings, __IF_DB__
            val session: SessionSettings, __IF_AUTH__
        ) {
            companion object {
                fun fromEnvironment(): Settings =
                    environment(::env) {
                        Settings(
                            port = int("PORT", "HTTP port", default = DEFAULT_PORT),
                            database = databaseSettings(), __IF_DB__
                            session = __IF_AUTH__
                                SessionSettings( __IF_AUTH__
                                    secret = optionalSecret("SESSION_SECRET", "Signs session cookies, at least 32 characters"), __IF_AUTH__
                                    secureCookie = boolean("COOKIE_SECURE", "Send the session cookie over HTTPS only", default = true), __IF_AUTH__
                                ), __IF_AUTH__
                        )
                    }
            }
        }
        __IF_DB__
        private fun EnvironmentScope.databaseSettings(): DatabaseSettings { __IF_DB__
            val url = __IF_DB__
                string( __IF_DB__
                    "DATABASE_URL", __IF_DB__
                    "JDBC URL of the Postgres database, or a postgresql://user:password@host:port/name URL", __IF_DB__
                    example = "jdbc:postgresql://localhost:5432/app", __IF_DB__
                ) __IF_DB__
            if (url.startsWith("jdbc:")) { __IF_DB__
                return DatabaseSettings(url, string("POSTGRES_USER", "Database user"), secret("POSTGRES_PASSWORD", "Database password")) __IF_DB__
            } __IF_DB__
            val uri = URI(url) __IF_DB__
            val credentials = __IF_DB__
                uri.rawUserInfo __IF_DB__
                    .orEmpty() __IF_DB__
                    .split(':', limit = 2) __IF_DB__
                    .map { URLDecoder.decode(it, Charsets.UTF_8) } __IF_DB__
            val port = if (uri.port == -1) "" else ":${uri.port}" __IF_DB__
            val query = uri.rawQuery?.let { "?$it" }.orEmpty() __IF_DB__
            return DatabaseSettings( __IF_DB__
                "jdbc:postgresql://${uri.host}$port${uri.rawPath}$query", __IF_DB__
                credentials.getOrElse(0) { "" }, __IF_DB__
                credentials.getOrElse(1) { "" }, __IF_DB__
            ) __IF_DB__
        } __IF_DB__
        """;

    private static final String PLATFORM_ERRORS_KT = """
        import __KERNEL__.DomainException
        import io.github.nijasc.ktor.svelte.ValidationException
        import io.ktor.http.HttpStatusCode
        import io.ktor.http.content.OutgoingContent
        import io.ktor.server.application.Application
        import io.ktor.server.application.install
        import io.ktor.server.application.log
        import io.ktor.server.plugins.BadRequestException
        import io.ktor.server.plugins.NotFoundException
        import io.ktor.server.plugins.statuspages.StatusPages
        import io.ktor.server.request.path
        import io.ktor.server.response.respond
        import kotlinx.serialization.Serializable

        @Serializable
        data class Problem(
            val message: String,
        )

        class ApiException(
            val status: HttpStatusCode,
            override val message: String,
        ) : RuntimeException(message)

        fun Application.configureErrors() {
            install(StatusPages) {
                exception<DomainException> { call, cause ->
                    call.respond(cause.status(), Problem(cause.message))
                }
                exception<ApiException> { call, cause ->
                    call.respond(cause.status, Problem(cause.message))
                }
                exception<BadRequestException> { call, _ ->
                    call.respond(HttpStatusCode.BadRequest, Problem("The request is not valid."))
                }
                exception<NotFoundException> { call, _ ->
                    call.respond(HttpStatusCode.NotFound, Problem("That does not exist."))
                }
                exception<Exception> { call, cause ->
                    if (cause is ValidationException) throw cause
                    call.application.log.error("Request failed", cause)
                    call.respond(HttpStatusCode.InternalServerError, Problem("Something went wrong."))
                }
                status(HttpStatusCode.NotFound) { status ->
                    if (content is OutgoingContent.NoContent && call.request.path().startsWith("/api/")) {
                        call.respond(status, Problem("That does not exist."))
                    }
                }
            }
        }

        private fun DomainException.status(): HttpStatusCode =
            when (this) {
                is DomainException.Invalid -> HttpStatusCode.UnprocessableEntity
                is DomainException.NotFound -> HttpStatusCode.NotFound
                is DomainException.Conflict -> HttpStatusCode.Conflict
                is DomainException.Forbidden -> HttpStatusCode.Forbidden
            }
        """;

    private static final String PLATFORM_DATABASE_KT = """
        import com.zaxxer.hikari.HikariConfig
        import com.zaxxer.hikari.HikariDataSource
        import io.ktor.server.application.Application
        import io.ktor.server.application.ApplicationStarted
        import io.ktor.server.application.ApplicationStopped
        import kotlinx.coroutines.Dispatchers
        import kotlinx.coroutines.withContext
        import org.flywaydb.core.Flyway __IF_FLYWAY__
        import org.jetbrains.exposed.v1.core.Table __IF_SCHEMA__
        import org.jetbrains.exposed.v1.jdbc.Database
        import org.jetbrains.exposed.v1.jdbc.SchemaUtils __IF_SCHEMA__
        import org.jetbrains.exposed.v1.jdbc.transactions.transaction

        private const val MAX_POOL_SIZE = 10
        private const val CONNECTION_TIMEOUT_MILLIS = 5_000L

        data class DatabaseSettings( __IF_LAYERS__
            val url: String, __IF_LAYERS__
            val user: String, __IF_LAYERS__
            val password: String, __IF_LAYERS__
        ) __IF_LAYERS__
        __IF_LAYERS__
        fun Application.configureDatabase(settings: DatabaseSettings) { __IF_FLYWAY__
        fun Application.configureDatabase( __IF_SCHEMA__
            settings: DatabaseSettings, __IF_SCHEMA__
            vararg tables: Table, __IF_SCHEMA__
        ) { __IF_SCHEMA__
            monitor.subscribe(ApplicationStarted) {
                val dataSource =
                    HikariDataSource(
                        HikariConfig().apply {
                            jdbcUrl = settings.url
                            username = settings.user
                            password = settings.password
                            maximumPoolSize = MAX_POOL_SIZE
                            connectionTimeout = CONNECTION_TIMEOUT_MILLIS
                        },
                    )
                monitor.subscribe(ApplicationStopped) { dataSource.close() }
                Database.connect(dataSource)
                transaction { SchemaUtils.create(*tables) } __IF_SCHEMA__
                Flyway __IF_FLYWAY__
                    .configure() __IF_FLYWAY__
                    .dataSource(dataSource) __IF_FLYWAY__
                    .load() __IF_FLYWAY__
                    .migrate() __IF_FLYWAY__
            }
        }

        suspend fun <T> dbQuery(block: () -> T): T = withContext(Dispatchers.IO) { transaction { block() } }
        """;

    private static final String PLATFORM_SESSIONS_KT = """
        import __KERNEL__.DomainException
        import __KERNEL__.UserId
        import io.ktor.http.HttpStatusCode
        import io.ktor.server.application.Application
        import io.ktor.server.application.ApplicationCall
        import io.ktor.server.application.install
        import io.ktor.server.application.log
        import io.ktor.server.auth.Authentication
        import io.ktor.server.auth.principal
        import io.ktor.server.auth.session
        import io.ktor.server.response.respond
        import io.ktor.server.sessions.SessionTransportTransformerMessageAuthentication
        import io.ktor.server.sessions.Sessions
        import io.ktor.server.sessions.clear
        import io.ktor.server.sessions.cookie
        import io.ktor.server.sessions.sessions
        import io.ktor.server.sessions.set
        import kotlinx.serialization.Serializable
        import java.security.SecureRandom
        import java.util.Base64
        import kotlin.uuid.Uuid

        const val SESSION = "session"

        private const val MIN_SECRET_LENGTH = 32
        private const val SESSION_SECONDS = 60L * 60 * 24 * 7

        data class SessionSettings( __IF_LAYERS__
            val secret: String?, __IF_LAYERS__
            val secureCookie: Boolean, __IF_LAYERS__
        ) __IF_LAYERS__
        __IF_LAYERS__
        @Serializable
        data class UserSession(
            val userId: String,
            val username: String,
        )

        fun Application.configureSessions(settings: SessionSettings) {
            val secret = settings.secret ?: temporarySecret()
            require(secret.length >= MIN_SECRET_LENGTH) { "SESSION_SECRET needs at least $MIN_SECRET_LENGTH characters." }
            install(Sessions) {
                cookie<UserSession>(SESSION) {
                    cookie.path = "/"
                    cookie.httpOnly = true
                    cookie.secure = settings.secureCookie
                    cookie.maxAgeInSeconds = SESSION_SECONDS
                    cookie.extensions["SameSite"] = "Lax"
                    transform(SessionTransportTransformerMessageAuthentication(secret.toByteArray()))
                }
            }
            install(Authentication) {
                session<UserSession>(SESSION) {
                    validate { it }
                    challenge { call.respond(HttpStatusCode.Unauthorized, Problem("Sign in first.")) }
                }
            }
        }

        fun ApplicationCall.userId(): UserId = UserId(Uuid.parse(currentSession().userId))

        fun ApplicationCall.username(): String = currentSession().username

        fun ApplicationCall.startSession(
            userId: UserId,
            username: String,
        ) {
            sessions.set(UserSession(userId.value.toString(), username))
        }

        fun ApplicationCall.endSession() {
            sessions.clear<UserSession>()
        }

        private fun ApplicationCall.currentSession(): UserSession = principal<UserSession>() ?: throw DomainException.Forbidden("Sign in first.")

        private fun Application.temporarySecret(): String {
            log.warn("SESSION_SECRET is not set, so everyone is signed out when the app restarts.")
            val bytes = ByteArray(MIN_SECRET_LENGTH)
            SecureRandom().nextBytes(bytes)
            return Base64.getEncoder().encodeToString(bytes)
        }
        """;

    private static final String FEATURE_DOMAIN_KT = """
        import __KERNEL__.DomainException
        import __KERNEL__.UserId __IF_OWNED__
        import kotlin.uuid.Uuid

        @JvmInline
        value class __AGGREGATE__Id(
            val value: Uuid,
        )

        @JvmInline
        value class __AGGREGATE__Name(
            val value: String,
        ) {
            init {
                if (value.isBlank()) throw DomainException.Invalid("__ARTICLE__ __HUMAN__ needs a name.")
                if (value.length > MAX_LENGTH) throw DomainException.Invalid("The name of __ARTICLE_LOWER__ __HUMAN__ has at most $MAX_LENGTH characters.")
            }

            companion object {
                const val MAX_LENGTH = 200
            }
        }

        data class __AGGREGATE__(
            val id: __AGGREGATE__Id,
            val owner: UserId, __IF_OWNED__
            val name: __AGGREGATE__Name,
        )
        """;

    private static final String FEATURE_PORT_KT = """
        import __DOMAIN__.__AGGREGATE__
        import __KERNEL__.UserId __IF_OWNED__

        interface __PORT__ {
            suspend fun add(__VARIABLE__: __AGGREGATE__)

            suspend fun all(): List<__AGGREGATE__> __IF_SHARED__
            suspend fun ownedBy(owner: UserId): List<__AGGREGATE__> __IF_OWNED__
        }
        """;

    private static final String FEATURE_CREATE_KT = """
        import __DOMAIN__.__AGGREGATE__
        import __DOMAIN__.__AGGREGATE__Id
        import __DOMAIN__.__AGGREGATE__Name
        import __KERNEL__.UserId __IF_OWNED__
        import __PORTS__.__PORT__
        import kotlin.uuid.Uuid

        class Create__AGGREGATE__(
            private val __PORT_VARIABLE__: __PORT__,
        ) {
            suspend operator fun invoke(name: String): __AGGREGATE__ { __IF_SHARED__
                val __VARIABLE__ = __AGGREGATE__(__AGGREGATE__Id(Uuid.random()), __AGGREGATE__Name(name.trim())) __IF_SHARED__
            suspend operator fun invoke( __IF_OWNED__
                owner: UserId, __IF_OWNED__
                name: String, __IF_OWNED__
            ): __AGGREGATE__ { __IF_OWNED__
                val __VARIABLE__ = __AGGREGATE__(__AGGREGATE__Id(Uuid.random()), owner, __AGGREGATE__Name(name.trim())) __IF_OWNED__
                __PORT_VARIABLE__.add(__VARIABLE__)
                return __VARIABLE__
            }
        }
        """;

    private static final String FEATURE_LIST_KT = """
        import __DOMAIN__.__AGGREGATE__
        import __KERNEL__.UserId __IF_OWNED__
        import __PORTS__.__PORT__

        class List__PORT__(
            private val __PORT_VARIABLE__: __PORT__,
        ) {
            suspend operator fun invoke(): List<__AGGREGATE__> = __PORT_VARIABLE__.all() __IF_SHARED__
            suspend operator fun invoke(owner: UserId): List<__AGGREGATE__> = __PORT_VARIABLE__.ownedBy(owner) __IF_OWNED__
        }
        """;

    private static final String FEATURE_ROUTES_KT = """
        import __APPLICATION__.Create__AGGREGATE__
        import __APPLICATION__.List__PORT__
        import __DOMAIN__.__AGGREGATE__
        import __DOMAIN__.__AGGREGATE__Name
        import __PLATFORM__.SESSION __IF_OWNED__
        import __PLATFORM__.userId __IF_OWNED__
        import io.github.nijasc.ktor.svelte.Validated
        import io.github.nijasc.ktor.svelte.Validator
        import io.ktor.http.HttpStatusCode
        import io.ktor.openapi.JsonSchema
        import io.ktor.server.auth.authenticate __IF_OWNED__
        import io.ktor.server.request.receive
        import io.ktor.server.response.respond
        import io.ktor.server.routing.Route
        import io.ktor.server.routing.get
        import io.ktor.server.routing.post
        import io.ktor.server.routing.route
        import kotlinx.serialization.Serializable

        @Serializable
        data class New__AGGREGATE__(
            @JsonSchema.MaxLength(__AGGREGATE__Name.MAX_LENGTH)
            val name: String,
        ) : Validated {
            override fun Validator.rules() {
                check(::name, name.isNotBlank()) { "Enter a name." }
            }
        }

        @Serializable
        data class __AGGREGATE__View(
            val id: String,
            val name: String,
        )

        fun Route.__FEATURE__Routes(
            create__AGGREGATE__: Create__AGGREGATE__,
            list__PORT__: List__PORT__,
        ) {
            route("/api/__FEATURE__") { __IF_SHARED__
                get { __IF_SHARED__
                    call.respond(list__PORT__().map { it.toView() }) __IF_SHARED__
                } __IF_SHARED__
                post { __IF_SHARED__
                    val request = call.receive<New__AGGREGATE__>() __IF_SHARED__
                    call.respond(HttpStatusCode.Created, create__AGGREGATE__(request.name).toView()) __IF_SHARED__
                } __IF_SHARED__
            } __IF_SHARED__
            authenticate(SESSION) { __IF_OWNED__
                route("/api/__FEATURE__") { __IF_OWNED__
                    get { __IF_OWNED__
                        call.respond(list__PORT__(call.userId()).map { it.toView() }) __IF_OWNED__
                    } __IF_OWNED__
                    post { __IF_OWNED__
                        val request = call.receive<New__AGGREGATE__>() __IF_OWNED__
                        call.respond(HttpStatusCode.Created, create__AGGREGATE__(call.userId(), request.name).toView()) __IF_OWNED__
                    } __IF_OWNED__
                } __IF_OWNED__
            } __IF_OWNED__
        }

        private fun __AGGREGATE__.toView() = __AGGREGATE__View(id.value.toString(), name.value)
        """;

    private static final String FEATURE_MEMORY_KT = """
        import __PORTS__.__PORT__
        import __DOMAIN__.__AGGREGATE__
        import __DOMAIN__.__AGGREGATE__Id
        import __KERNEL__.UserId __IF_OWNED__
        import java.util.concurrent.ConcurrentHashMap

        class InMemory__PORT__ : __PORT__ {
            private val items = ConcurrentHashMap<__AGGREGATE__Id, __AGGREGATE__>()

            override suspend fun add(__VARIABLE__: __AGGREGATE__) {
                items[__VARIABLE__.id] = __VARIABLE__
            }

            override suspend fun all(): List<__AGGREGATE__> = items.values.sortedBy { it.name.value } __IF_SHARED__
            override suspend fun ownedBy(owner: UserId): List<__AGGREGATE__> = __IF_OWNED__
                items.values __IF_OWNED__
                    .filter { it.owner == owner } __IF_OWNED__
                    .sortedBy { it.name.value } __IF_OWNED__
        }
        """;

    private static final String FEATURE_EXPOSED_KT = """
        import __PORTS__.__PORT__
        import __DOMAIN__.__AGGREGATE__
        import __DOMAIN__.__AGGREGATE__Id
        import __DOMAIN__.__AGGREGATE__Name
        import __KERNEL__.UserId __IF_OWNED__
        import __DATABASE__.dbQuery
        import org.jetbrains.exposed.v1.core.ResultRow
        import org.jetbrains.exposed.v1.core.Table
        import org.jetbrains.exposed.v1.core.eq __IF_OWNED__
        import org.jetbrains.exposed.v1.jdbc.insert
        import org.jetbrains.exposed.v1.jdbc.selectAll
        import kotlin.uuid.Uuid

        private const val ID_LENGTH = 36

        object __AGGREGATE__Table : Table("__TABLE__") {
            val id = varchar("id", ID_LENGTH)
            val owner = varchar("owner_id", ID_LENGTH) __IF_OWNED__
            val name = varchar("name", __AGGREGATE__Name.MAX_LENGTH)

            override val primaryKey = PrimaryKey(id)
        }

        class Exposed__PORT__ : __PORT__ {
            override suspend fun add(__VARIABLE__: __AGGREGATE__) {
                dbQuery {
                    __AGGREGATE__Table.insert {
                        it[__AGGREGATE__Table.id] = __VARIABLE__.id.value.toString()
                        it[__AGGREGATE__Table.owner] = __VARIABLE__.owner.value.toString() __IF_OWNED__
                        it[__AGGREGATE__Table.name] = __VARIABLE__.name.value
                    }
                }
            }

            override suspend fun all(): List<__AGGREGATE__> = __IF_SHARED__
            override suspend fun ownedBy(owner: UserId): List<__AGGREGATE__> = __IF_OWNED__
                dbQuery {
                    __AGGREGATE__Table
                        .selectAll()
                        .where { __AGGREGATE__Table.owner eq owner.value.toString() } __IF_OWNED__
                        .orderBy(__AGGREGATE__Table.name)
                        .map { it.to__AGGREGATE__() }
                }
        }

        private fun ResultRow.to__AGGREGATE__() =
            __AGGREGATE__(
                __AGGREGATE__Id(Uuid.parse(this[__AGGREGATE__Table.id])),
                UserId(Uuid.parse(this[__AGGREGATE__Table.owner])), __IF_OWNED__
                __AGGREGATE__Name(this[__AGGREGATE__Table.name]),
            )
        """;

    private static final String FEATURE_TEST_KT = """
        import __PERSISTENCE__.InMemory__PORT__
        import __KERNEL__.DomainException
        import __KERNEL__.UserId __IF_OWNED__
        import kotlinx.coroutines.runBlocking
        import kotlin.test.Test
        import kotlin.test.assertEquals
        import kotlin.test.assertFailsWith
        import kotlin.uuid.Uuid __IF_OWNED__

        class Create__AGGREGATE__Test {
            private val __PORT_VARIABLE__ = InMemory__PORT__()
            private val create__AGGREGATE__ = Create__AGGREGATE__(__PORT_VARIABLE__)
            private val list__PORT__ = List__PORT__(__PORT_VARIABLE__)
            private val owner = UserId(Uuid.random()) __IF_OWNED__

            @Test
            fun `a new __HUMAN__ is trimmed and listed`() =
                runBlocking {
                    create__AGGREGATE__("  First  ") __IF_SHARED__
                    assertEquals(listOf("First"), list__PORT__().map { it.name.value }) __IF_SHARED__
                    create__AGGREGATE__(owner, "  First  ") __IF_OWNED__
                    assertEquals(listOf("First"), list__PORT__(owner).map { it.name.value }) __IF_OWNED__
                }

            @Test
            fun `a blank name is rejected`() {
                assertFailsWith<DomainException.Invalid> { runBlocking { create__AGGREGATE__(" ") } } __IF_SHARED__
                assertFailsWith<DomainException.Invalid> { runBlocking { create__AGGREGATE__(owner, " ") } } __IF_OWNED__
            }
        }
        """;

    private static final String FEATURE_CONTRACT_KT = """
        import __PORTS__.__PORT__
        import __DOMAIN__.__AGGREGATE__
        import __DOMAIN__.__AGGREGATE__Id
        import __DOMAIN__.__AGGREGATE__Name
        import __KERNEL__.UserId __IF_OWNED__
        import kotlinx.coroutines.runBlocking
        import kotlin.test.Test
        import kotlin.test.assertEquals
        import kotlin.uuid.Uuid

        abstract class __PORT__Contract {
            private val owner = UserId(Uuid.random()) __IF_OWNED__
            __IF_OWNED__
            protected abstract fun empty(): __PORT__

            private fun new__AGGREGATE__(name: String) = __AGGREGATE__(__AGGREGATE__Id(Uuid.random()), __AGGREGATE__Name(name)) __IF_SHARED__
            private fun new__AGGREGATE__( __IF_OWNED__
                name: String, __IF_OWNED__
                owner: UserId = this.owner, __IF_OWNED__
            ) = __AGGREGATE__(__AGGREGATE__Id(Uuid.random()), owner, __AGGREGATE__Name(name)) __IF_OWNED__

            @Test
            fun `an added __HUMAN__ comes back`() =
                runBlocking {
                    val __PORT_VARIABLE__ = empty()
                    val __VARIABLE__ = new__AGGREGATE__("First")
                    __PORT_VARIABLE__.add(__VARIABLE__)
                    assertEquals(listOf(__VARIABLE__), __PORT_VARIABLE__.all()) __IF_SHARED__
                    assertEquals(listOf(__VARIABLE__), __PORT_VARIABLE__.ownedBy(owner)) __IF_OWNED__
                }

            @Test
            fun `__HUMAN_PLURAL__ come sorted by name`() =
                runBlocking {
                    val __PORT_VARIABLE__ = empty()
                    __PORT_VARIABLE__.add(new__AGGREGATE__("B"))
                    __PORT_VARIABLE__.add(new__AGGREGATE__("A"))
                    assertEquals(listOf("A", "B"), __PORT_VARIABLE__.all().map { it.name.value }) __IF_SHARED__
                    assertEquals(listOf("A", "B"), __PORT_VARIABLE__.ownedBy(owner).map { it.name.value }) __IF_OWNED__
                }
            __IF_OWNED__
            @Test __IF_OWNED__
            fun `__HUMAN_PLURAL__ of other owners stay hidden`() = __IF_OWNED__
                runBlocking { __IF_OWNED__
                    val __PORT_VARIABLE__ = empty() __IF_OWNED__
                    __PORT_VARIABLE__.add(new__AGGREGATE__("Theirs", UserId(Uuid.random()))) __IF_OWNED__
                    assertEquals(emptyList<__AGGREGATE__>(), __PORT_VARIABLE__.ownedBy(owner)) __IF_OWNED__
                } __IF_OWNED__
        }
        """;

    private static final String FEATURE_MEMORY_TEST_KT = """
        import __PORTS__.__PORT__

        class InMemory__PORT__Test : __PORT__Contract() {
            override fun empty(): __PORT__ = InMemory__PORT__()
        }
        """;

    private static final String FEATURE_EXPOSED_TEST_KT = """
        import __PORTS__.__PORT__
        import org.jetbrains.exposed.v1.jdbc.Database
        import org.jetbrains.exposed.v1.jdbc.SchemaUtils
        import org.jetbrains.exposed.v1.jdbc.transactions.transaction
        import org.testcontainers.junit.jupiter.Container
        import org.testcontainers.junit.jupiter.Testcontainers
        import org.testcontainers.postgresql.PostgreSQLContainer

        @Testcontainers(disabledWithoutDocker = true)
        class Exposed__PORT__Test : __PORT__Contract() {
            override fun empty(): __PORT__ {
                Database.connect(postgres.jdbcUrl, user = postgres.username, password = postgres.password)
                transaction {
                    SchemaUtils.drop(__AGGREGATE__Table)
                    SchemaUtils.create(__AGGREGATE__Table)
                }
                return Exposed__PORT__()
            }

            companion object {
                @Container
                @JvmField
                val postgres = PostgreSQLContainer("postgres:18-alpine")
            }
        }
        """;

    private static final String APPLICATION_TEST_KT = """
        import __PLATFORM__.SessionSettings __IF_OWNED__
        import io.ktor.client.plugins.cookies.HttpCookies __IF_OWNED__
        import io.ktor.client.request.get
        import io.ktor.client.request.post
        import io.ktor.client.request.setBody
        import io.ktor.client.statement.bodyAsText
        import io.ktor.http.ContentType
        import io.ktor.http.HttpStatusCode
        import io.ktor.http.contentType
        import io.ktor.server.testing.testApplication
        import kotlin.test.Test
        import kotlin.test.assertContains
        import kotlin.test.assertEquals

        private val testSession = SessionSettings("a".repeat(32), secureCookie = false) __IF_OWNED__
        __IF_OWNED__
        class ApplicationTest {
            @Test
            fun `a new __HUMAN__ shows up in the list`() =
                testApplication {
                    application { app(Wiring.inMemory()) } __IF_SHARED__
                    application { app(Wiring.inMemory(), testSession) } __IF_OWNED__
                    val client = createClient { install(HttpCookies) } __IF_OWNED__
                    client.post("/api/auth/register") { __IF_OWNED__
                        contentType(ContentType.Application.Json) __IF_OWNED__
                        setBody("{\\"username\\":\\"ada\\",\\"password\\":\\"correct horse battery\\"}") __IF_OWNED__
                    } __IF_OWNED__
                    val created =
                        client.post("/api/__FEATURE__") {
                            contentType(ContentType.Application.Json)
                            setBody("{\\"name\\":\\"First\\"}")
                        }
                    assertEquals(HttpStatusCode.Created, created.status)
                    assertContains(client.get("/api/__FEATURE__").bodyAsText(), "First")
                }
            __IF_OWNED__
            @Test __IF_OWNED__
            fun `__HUMAN_PLURAL__ need a signed in user`() = __IF_OWNED__
                testApplication { __IF_OWNED__
                    application { app(Wiring.inMemory(), testSession) } __IF_OWNED__
                    assertEquals(HttpStatusCode.Unauthorized, client.get("/api/__FEATURE__").status) __IF_OWNED__
                } __IF_OWNED__
        }
        """;

    private static final String AUTH_USER_KT = """
        import __KERNEL__.DomainException
        import __KERNEL__.UserId

        @JvmInline
        value class Username(
            val value: String,
        ) {
            init {
                if (value.isBlank()) throw DomainException.Invalid("Pick a username.")
                if (value.length > MAX_LENGTH) throw DomainException.Invalid("A username has at most $MAX_LENGTH characters.")
            }

            companion object {
                const val MAX_LENGTH = 64
            }
        }

        data class User(
            val id: UserId,
            val username: Username,
            val passwordHash: String,
        )
        """;

    private static final String AUTH_USERS_KT = """
        import __DOMAIN__.User
        import __DOMAIN__.Username

        interface Users {
            suspend fun add(user: User): Boolean

            suspend fun find(username: Username): User?
        }
        """;

    private static final String AUTH_REGISTER_KT = """
        import __DOMAIN__.User
        import __DOMAIN__.Username
        import __KERNEL__.DomainException
        import __KERNEL__.UserId
        import __PORTS__.PasswordHasher
        import __PORTS__.Users
        import kotlin.uuid.Uuid

        class RegisterUser(
            private val users: Users,
            private val passwords: PasswordHasher,
        ) {
            suspend operator fun invoke(
                username: String,
                password: String,
            ): User {
                val user = User(UserId(Uuid.random()), Username(username.trim()), passwords.hash(password))
                if (!users.add(user)) throw DomainException.Conflict("That username is taken.")
                return user
            }
        }
        """;

    private static final String AUTH_SIGN_IN_KT = """
        import __DOMAIN__.User
        import __DOMAIN__.Username
        import __PORTS__.PasswordHasher
        import __PORTS__.Users

        private const val DECOY_PASSWORD = "a password nobody has"

        class SignIn(
            private val users: Users,
            private val passwords: PasswordHasher,
        ) {
            private var decoyHash: String? = null

            suspend operator fun invoke(
                username: String,
                password: String,
            ): User? {
                val user = users.find(Username(username.trim()))
                val matches = passwords.matches(password, user?.passwordHash ?: decoyHash())
                return user?.takeIf { matches }
            }

            private suspend fun decoyHash(): String = decoyHash ?: passwords.hash(DECOY_PASSWORD).also { decoyHash = it }
        }
        """;

    private static final String AUTH_ROUTES_KT = """
        import __APPLICATION__.RegisterUser
        import __APPLICATION__.SignIn
        import __DOMAIN__.Username
        import __PLATFORM__.Problem
        import __PLATFORM__.SESSION
        import __PLATFORM__.endSession
        import __PLATFORM__.startSession
        import __PLATFORM__.username
        import io.github.nijasc.ktor.svelte.Validated
        import io.github.nijasc.ktor.svelte.Validator
        import io.ktor.http.HttpStatusCode
        import io.ktor.openapi.JsonSchema
        import io.ktor.server.auth.authenticate
        import io.ktor.server.request.receive
        import io.ktor.server.response.respond
        import io.ktor.server.routing.Route
        import io.ktor.server.routing.get
        import io.ktor.server.routing.post
        import io.ktor.server.routing.route
        import kotlinx.serialization.Serializable

        private const val MIN_PASSWORD_LENGTH = 12
        private const val MAX_PASSWORD_LENGTH = 200

        @Serializable
        data class CurrentUser(
            val username: String,
        )

        @Serializable
        data class Credentials(
            @JsonSchema.MaxLength(Username.MAX_LENGTH)
            val username: String,
            @JsonSchema.MinLength(MIN_PASSWORD_LENGTH)
            @JsonSchema.MaxLength(MAX_PASSWORD_LENGTH)
            val password: String,
        ) : Validated {
            override fun Validator.rules() {
                check(::username, username.isNotBlank()) { "Pick a username." }
            }
        }

        fun Route.authRoutes(
            registerUser: RegisterUser,
            signIn: SignIn,
        ) {
            route("/api/auth") {
                post("/register") {
                    val credentials = call.receive<Credentials>()
                    val user = registerUser(credentials.username, credentials.password)
                    call.startSession(user.id, user.username.value)
                    call.respond(HttpStatusCode.Created, CurrentUser(user.username.value))
                }
                post("/login") {
                    val credentials = call.receive<Credentials>()
                    val user = signIn(credentials.username, credentials.password)
                    if (user == null) {
                        call.respond(HttpStatusCode.Unauthorized, Problem("Wrong username or password."))
                        return@post
                    }
                    call.startSession(user.id, user.username.value)
                    call.respond(CurrentUser(user.username.value))
                }
                post("/logout") {
                    call.endSession()
                    call.respond(HttpStatusCode.NoContent)
                }
                authenticate(SESSION) {
                    get("/me") {
                        call.respond(CurrentUser(call.username()))
                    }
                }
            }
        }
        """;

    private static final String AUTH_MEMORY_USERS_KT = """
        import __PORTS__.Users
        import __DOMAIN__.User
        import __DOMAIN__.Username
        import java.util.concurrent.ConcurrentHashMap

        class InMemoryUsers : Users {
            private val users = ConcurrentHashMap<Username, User>()

            override suspend fun add(user: User): Boolean = users.putIfAbsent(user.username, user) == null

            override suspend fun find(username: Username): User? = users[username]
        }
        """;

    private static final String AUTH_EXPOSED_USERS_KT = """
        import __PORTS__.Users
        import __DOMAIN__.User
        import __DOMAIN__.Username
        import __KERNEL__.UserId
        import __DATABASE__.dbQuery
        import org.jetbrains.exposed.v1.core.ResultRow
        import org.jetbrains.exposed.v1.core.Table
        import org.jetbrains.exposed.v1.core.eq
        import org.jetbrains.exposed.v1.jdbc.insertIgnore
        import org.jetbrains.exposed.v1.jdbc.selectAll
        import kotlin.uuid.Uuid

        private const val ID_LENGTH = 36
        private const val HASH_LENGTH = 255

        object UserTable : Table("users") {
            val id = varchar("id", ID_LENGTH)
            val username = varchar("username", Username.MAX_LENGTH).uniqueIndex()
            val passwordHash = varchar("password_hash", HASH_LENGTH)

            override val primaryKey = PrimaryKey(id)
        }

        class ExposedUsers : Users {
            override suspend fun add(user: User): Boolean =
                dbQuery {
                    UserTable
                        .insertIgnore {
                            it[UserTable.id] = user.id.value.toString()
                            it[UserTable.username] = user.username.value
                            it[UserTable.passwordHash] = user.passwordHash
                        }.insertedCount > 0
                }

            override suspend fun find(username: Username): User? =
                dbQuery {
                    UserTable
                        .selectAll()
                        .where { UserTable.username eq username.value }
                        .singleOrNull()
                        ?.toUser()
                }
        }

        private fun ResultRow.toUser() =
            User(
                UserId(Uuid.parse(this[UserTable.id])),
                Username(this[UserTable.username]),
                this[UserTable.passwordHash],
            )
        """;

    private static final String AUTH_TEST_KT = """
        import __PERSISTENCE__.InMemoryUsers
        import __KERNEL__.DomainException
        import __PORTS__.PasswordHasher
        import kotlinx.coroutines.runBlocking
        import kotlin.test.Test
        import kotlin.test.assertEquals
        import kotlin.test.assertFailsWith
        import kotlin.test.assertNull

        class SignInTest {
            private val passwords =
                object : PasswordHasher {
                    override suspend fun hash(password: String) = "plain:$password"

                    override suspend fun matches(
                        password: String,
                        hash: String,
                    ) = hash == "plain:$password"
                }
            private val users = InMemoryUsers()
            private val registerUser = RegisterUser(users, passwords)
            private val signIn = SignIn(users, passwords)

            @Test
            fun `a registered user signs in with the right password only`() =
                runBlocking {
                    registerUser("ada", "correct horse battery")
                    assertEquals("ada", signIn("ada", "correct horse battery")?.username?.value)
                    assertNull(signIn("ada", "wrong password"))
                    assertNull(signIn("grace", "correct horse battery"))
                }

            @Test
            fun `a taken username cannot register again`() {
                runBlocking { registerUser("ada", "correct horse battery") }
                assertFailsWith<DomainException.Conflict> { runBlocking { registerUser("ada", "another password") } }
            }
        }
        """;

    private static final String AUTH_USERS_CONTRACT_KT = """
        import __PORTS__.Users
        import __DOMAIN__.User
        import __DOMAIN__.Username
        import __KERNEL__.UserId
        import kotlinx.coroutines.runBlocking
        import kotlin.test.Test
        import kotlin.test.assertEquals
        import kotlin.test.assertFalse
        import kotlin.test.assertNull
        import kotlin.uuid.Uuid

        abstract class UsersContract {
            protected abstract fun empty(): Users

            private fun newUser(name: String) = User(UserId(Uuid.random()), Username(name), "hash")

            @Test
            fun `an added user is found by name`() =
                runBlocking {
                    val users = empty()
                    val ada = newUser("ada")
                    users.add(ada)
                    assertEquals(ada, users.find(Username("ada")))
                    assertNull(users.find(Username("grace")))
                }

            @Test
            fun `a taken username is not added again`() =
                runBlocking {
                    val users = empty()
                    users.add(newUser("ada"))
                    assertFalse(users.add(newUser("ada")))
                }
        }
        """;

    private static final String AUTH_MEMORY_USERS_TEST_KT = """
        import __PORTS__.Users

        class InMemoryUsersTest : UsersContract() {
            override fun empty(): Users = InMemoryUsers()
        }
        """;

    private static final String AUTH_EXPOSED_USERS_TEST_KT = """
        import __PORTS__.Users
        import org.jetbrains.exposed.v1.jdbc.Database
        import org.jetbrains.exposed.v1.jdbc.SchemaUtils
        import org.jetbrains.exposed.v1.jdbc.transactions.transaction
        import org.testcontainers.junit.jupiter.Container
        import org.testcontainers.junit.jupiter.Testcontainers
        import org.testcontainers.postgresql.PostgreSQLContainer

        @Testcontainers(disabledWithoutDocker = true)
        class ExposedUsersTest : UsersContract() {
            override fun empty(): Users {
                Database.connect(postgres.jdbcUrl, user = postgres.username, password = postgres.password)
                transaction {
                    SchemaUtils.drop(UserTable)
                    SchemaUtils.create(UserTable)
                }
                return ExposedUsers()
            }

            companion object {
                @Container
                @JvmField
                val postgres = PostgreSQLContainer("postgres:18-alpine")
            }
        }
        """;

    private static final String ARCHITECTURE_TEST_KT = """
        package __PACKAGE__

        import com.lemonappdev.konsist.api.Konsist
        import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
        import com.lemonappdev.konsist.api.verify.assertFalse
        import kotlin.test.Test

        private const val BASE = "__PACKAGE__"
        private val SHARED = setOf("kernel", "platform")
        private val FRAMEWORKS = listOf("io.ktor.", "org.jetbrains.exposed.", "kotlinx.serialization.", "com.zaxxer.", "org.flywaydb.")

        class ArchitectureTest {
            private val files = Konsist.scopeFromProduction().files

            @Test
            fun `the domain knows only the kernel`() {
                files.inLayer("domain").assertFalse { file ->
                    file.importNames().any { name ->
                        FRAMEWORKS.any(name::startsWith) || ".application." in name || ".adapters." in name || name.startsWith("$BASE.platform.")
                    }
                }
            }

            @Test
            fun `use cases never reach into adapters or frameworks`() {
                files.inLayer("application").assertFalse { file ->
                    file.importNames().any { name -> FRAMEWORKS.any(name::startsWith) || ".adapters." in name }
                }
            }

            @Test
            fun `features never use each other`() {
                files.assertFalse { file ->
                    val own = featureOf(file.packageName())
                    own != null && file.importNames().any { name -> featureOf(name).let { it != null && it != own } }
                }
            }

            @Test
            fun `the kernel depends on nothing else`() {
                files.filter { moduleOf(it.packageName()) == "kernel" }.assertFalse { file ->
                    file.importNames().any { name -> FRAMEWORKS.any(name::startsWith) || (name.startsWith("$BASE.") && moduleOf(name) != "kernel") }
                }
            }

            @Test
            fun `the platform knows no feature`() {
                files.filter { moduleOf(it.packageName()) == "platform" }.assertFalse { file ->
                    file.importNames().any { featureOf(it) != null }
                }
            }
        }

        private fun KoFileDeclaration.packageName() = packagee?.name.orEmpty()

        private fun KoFileDeclaration.importNames() = imports.map { it.name }

        private fun List<KoFileDeclaration>.inLayer(layer: String) = filter { featureOf(it.packageName()) != null && ".$layer" in it.packageName() }

        private fun moduleOf(name: String): String? = name.takeIf { it.startsWith("$BASE.") }?.removePrefix("$BASE.")?.substringBefore('.')

        private fun featureOf(name: String): String? = moduleOf(name)?.takeIf { it !in SHARED }
        """;

    private static final String EMPTY_APPLICATION_TEST_KT = """
        import __PLATFORM__.SessionSettings __IF_AUTH__
        import io.ktor.client.request.get
        import io.ktor.client.statement.bodyAsText
        import io.ktor.http.HttpStatusCode
        import io.ktor.server.testing.testApplication
        import kotlin.test.Test
        import kotlin.test.assertContains
        import kotlin.test.assertEquals

        class ApplicationTest {
            @Test
            fun `an unknown api path answers with a json problem`() =
                testApplication {
                    application { app(Wiring.inMemory()) } __IF_SHARED__
                    application { app(Wiring.inMemory(), SessionSettings("a".repeat(32), secureCookie = false)) } __IF_AUTH__
                    val response = client.get("/api/nothing")
                    assertEquals(HttpStatusCode.NotFound, response.status)
                    assertContains(response.bodyAsText(), "That does not exist.")
                }
        }
        """;

    private static final String LAYERS_ARCHITECTURE_TEST_KT = """
        package __PACKAGE__

        import com.lemonappdev.konsist.api.Konsist
        import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
        import com.lemonappdev.konsist.api.verify.assertFalse
        import kotlin.test.Test

        private const val BASE = "__PACKAGE__"
        private val FRAMEWORKS = listOf("io.ktor.", "org.jetbrains.exposed.", "kotlinx.serialization.", "com.zaxxer.", "org.flywaydb.")
        private val DATABASE = listOf("org.jetbrains.exposed.", "com.zaxxer.", "org.flywaydb.")
        private const val DATABASE_FILE = "Database.kt"
        private val ALLOWED =
            mapOf(
                "domain" to setOf("domain"),
                "app" to setOf("app", "domain"),
                "api" to setOf("api", "app", "domain"),
                "infrastructure" to setOf("infrastructure", "domain"),
            )

        class ArchitectureTest {
            private val files = Konsist.scopeFromProduction().files

            @Test
            fun `each layer uses only the layers below it`() {
                files.filter { layerOf(it.packageName()) in ALLOWED }.assertFalse { file ->
                    val allowed = ALLOWED[layerOf(file.packageName())].orEmpty()
                    file.importNames().any { name -> layerOf(name.substringBeforeLast('.')).let { it != null && it !in allowed } }
                }
            }

            @Test
            fun `the domain and the use cases use no framework`() {
                files.filter { layerOf(it.packageName()) in setOf("domain", "app") }.assertFalse { file ->
                    file.importNames().any { name -> FRAMEWORKS.any(name::startsWith) }
                }
            }

            @Test
            fun `routes never touch the database`() {
                files.filter { layerOf(it.packageName()) == "api" }.assertFalse { file ->
                    file.importNames().any { name -> DATABASE.any(name::startsWith) }
                }
            }

            @Test
            fun `adapters use no serialization and no ktor outside the database setup`() {
                files.filter { layerOf(it.packageName()) == "infrastructure" }.assertFalse { file ->
                    file.importNames().any { name ->
                        name.startsWith("kotlinx.serialization.") || (name.startsWith("io.ktor.") && file.nameWithExtension != DATABASE_FILE)
                    }
                }
            }

            @Test
            fun `features never use each other`() {
                files.assertFalse { file ->
                    val own = featureOf(file.packageName())
                    own != null && file.importNames().any { name -> featureOf(name.substringBeforeLast('.')).let { it != null && it != own } }
                }
            }
        }

        private fun KoFileDeclaration.packageName() = packagee?.name.orEmpty()

        private fun KoFileDeclaration.importNames() = imports.map { it.name }

        private fun layerOf(packageName: String): String? =
            when {
                packageName == BASE -> "bootstrap"
                packageName.startsWith("$BASE.") -> packageName.removePrefix("$BASE.").substringBefore('.').takeIf { it in ALLOWED } ?: "bootstrap"
                else -> null
            }

        private fun featureOf(packageName: String): String? {
            if (layerOf(packageName) !in ALLOWED) return null
            return packageName.removePrefix("$BASE.").split('.').getOrNull(1)
        }
        """;

    private static final String FEATURE_PAGE_TYPED = """
        <script lang="ts">
            import { onMount } from 'svelte';
            import { api } from '#api';

            let items = $state<Awaited<ReturnType<typeof api.__FEATURE__.list>>>([]);
            let name = $state('');
            let error = $state('');

            async function load() {
                items = await api.__FEATURE__.list();
            }

            async function add(event: SubmitEvent) {
                event.preventDefault();
                error = '';
                try {
                    await api.__FEATURE__.create({ name });
                    name = '';
                    await load();
                } catch (failure) {
                    error = failure instanceof Error ? failure.message : 'Something went wrong.';
                }
            }

            onMount(load);
        </script>
        """;

    private static final String FEATURE_PAGE_FETCH = """
        <script lang="ts">
            import { onMount } from 'svelte';

            type Item = { id: string; name: string };

            let items = $state<Item[]>([]);
            let name = $state('');
            let error = $state('');

            async function load() {
                items = await (await fetch('/api/__FEATURE__')).json();
            }

            async function add(event: SubmitEvent) {
                event.preventDefault();
                error = '';
                const response = await fetch('/api/__FEATURE__', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ name })
                });
                if (!response.ok) {
                    error = (await response.json().catch(() => ({}))).message ?? 'Something went wrong.';
                    return;
                }
                name = '';
                await load();
            }

            onMount(load);
        </script>
        """;

    private static final String FEATURE_PAGE_MARKUP = """

        <main__MAIN__>
            <h1__HEADING__>__TITLE__</h1>
            <form__FORM__ onsubmit={add}>
                <input__INPUT__ bind:value={name} placeholder="Name of the new __AGGREGATE__" required />
                <button__BUTTON__ type="submit">Add</button>
            </form>
            {#if error}<p role="alert">{error}</p>{/if}
            <ul__LIST__>
                {#each items as item (item.id)}
                    <li__ITEM__>{item.name}</li>
                {/each}
            </ul>
        </main>
        """;

    private static final String AUTH_PASSWORD_HASHER_KT = """
        interface PasswordHasher {
            suspend fun hash(password: String): String

            suspend fun matches(
                password: String,
                hash: String,
            ): Boolean
        }
        """;

    private static final String AUTH_PBKDF2_KT = """
        import __PORTS__.PasswordHasher
        import kotlinx.coroutines.Dispatchers
        import kotlinx.coroutines.withContext
        import java.security.MessageDigest
        import java.security.SecureRandom
        import java.util.Base64
        import javax.crypto.SecretKeyFactory
        import javax.crypto.spec.PBEKeySpec

        private const val HASH_ITERATIONS = 600_000
        private const val HASH_BITS = 256
        private const val SALT_BYTES = 16

        class Pbkdf2PasswordHasher : PasswordHasher {
            override suspend fun hash(password: String): String =
                withContext(Dispatchers.Default) {
                    val salt = ByteArray(SALT_BYTES)
                    SecureRandom().nextBytes(salt)
                    val encoder = Base64.getEncoder()
                    "$HASH_ITERATIONS:${encoder.encodeToString(salt)}:${encoder.encodeToString(derive(password, salt, HASH_ITERATIONS))}"
                }

            override suspend fun matches(
                password: String,
                hash: String,
            ): Boolean =
                withContext(Dispatchers.Default) {
                    val (iterations, salt, expected) = hash.split(':')
                    val decoder = Base64.getDecoder()
                    MessageDigest.isEqual(decoder.decode(expected), derive(password, decoder.decode(salt), iterations.toInt()))
                }

            private fun derive(
                password: String,
                salt: ByteArray,
                iterations: Int,
            ): ByteArray =
                SecretKeyFactory
                    .getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, HASH_BITS))
                    .encoded
        }
        """;

    private static final String RELEASE_PLEASE_CONFIG = """
        {
          "$schema": "https://raw.githubusercontent.com/googleapis/release-please/main/schemas/config.json",
          "release-type": "simple",
          "include-component-in-tag": false,
          "bump-minor-pre-major": true,
          "packages": {
            ".": {
              "package-name": "__NAME__"
            }
          }
        }
        """;

    private static final String RELEASE_WORKFLOW = """
        name: Release

        on:
          push:
            branches: [main]

        permissions: {}

        jobs:
          release-please:
            runs-on: ubuntu-latest
            permissions:
              contents: write
              pull-requests: write
            steps:
              - uses: googleapis/release-please-action@45996ed1f6d02564a971a2fa1b5860e934307cf7
                with:
                  config-file: release-please-config.json
                  manifest-file: .release-please-manifest.json
        """;

    private static final String RELEASE_DEPLOY_JOB = """

          deploy:
            needs: release-please
            if: ${{ needs.release-please.outputs.release_created == 'true' }}
            permissions:
              contents: read
            uses: ./.github/workflows/deploy.yml
            with:
              ref: ${{ needs.release-please.outputs.tag_name }}
            secrets: inherit
        """;

    private static final String RAILWAY_PACKAGE = """
        {
          "name": "__NAME__-infrastructure",
          "private": true,
          "type": "module",
          "devDependencies": {
            "railway": "3.19.1"
          }
        }
        """;

    private static final String RAILWAY_CONFIG_WORKFLOW = """
        name: Railway config

        on:
          pull_request:
            types: [opened, synchronize, reopened, closed]
            paths:
              - .railway/**
              - package.json

        permissions: {}

        jobs:
          plan:
            if: ${{ github.event.action != 'closed' && github.event.pull_request.head.repo.full_name == github.repository }}
            runs-on: ubuntu-latest
            permissions:
              contents: read
              pull-requests: write
              id-token: write
            steps:
              - uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1
                with:
                  persist-credentials: false
              - uses: actions/setup-node@949feb2413d6458794dcd2491c4babbbce0c15c1
                with:
                  node-version: 24
              - uses: railwayapp/config@71a26b7e0f7abd0a2c5700007f2dfe2722c1fb4e
                with:
                  command: plan
                  cli-version: 5.77.0
                  railway-token: ${{ secrets.RAILWAY_TOKEN }}

          apply:
            if: ${{ github.event.action == 'closed' && github.event.pull_request.merged && github.event.pull_request.head.repo.full_name == github.repository }}
            runs-on: ubuntu-latest
            permissions:
              contents: read
              actions: read
              id-token: write
            steps:
              - uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1
                with:
                  ref: ${{ github.event.pull_request.merge_commit_sha }}
                  persist-credentials: false
              - uses: actions/setup-node@949feb2413d6458794dcd2491c4babbbce0c15c1
                with:
                  node-version: 24
              - uses: railwayapp/config@71a26b7e0f7abd0a2c5700007f2dfe2722c1fb4e
                with:
                  command: apply
                  cli-version: 5.77.0
                  railway-token: ${{ secrets.RAILWAY_TOKEN }}
        """;

    private static final String DEPLOY_WORKFLOW = """
        name: Deploy

        on:
        __TRIGGER__
          workflow_dispatch:

        permissions: {}

        concurrency:
          group: deploy
          cancel-in-progress: false

        jobs:
          deploy:
            runs-on: ubuntu-latest
            permissions:
              contents: read
            environment: production
            steps:
              - uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1
        __CHECKOUT__
              - uses: actions/setup-node@949feb2413d6458794dcd2491c4babbbce0c15c1
                with:
                  node-version: 24
              - run: npm install --global @railway/cli@5.77.0
              - run: railway up --ci --service __NAME__
                env:
                  RAILWAY_TOKEN: ${{ secrets.RAILWAY_TOKEN }}
        """;

    private static final String COMMIT_MSG_HOOK = """
        #!/bin/sh
        subject=$(head -n 1 "$1")
        case "$subject" in
          "Merge "*|"Revert "*|"fixup! "*|"squash! "*|"amend! "*) exit 0 ;;
        esac
        if printf '%s\\n' "$subject" | grep -Eq '^(build|chore|ci|docs|feat|fix|perf|refactor|revert|style|test)(\\([a-z0-9._/-]+\\))?!?: [^ ].*'; then
          exit 0
        fi
        echo "The commit message does not follow Conventional Commits:" >&2
        echo "  $subject" >&2
        echo "Write it as type(scope): summary, such as feat(orders): show the total." >&2
        echo "Types: build, chore, ci, docs, feat, fix, perf, refactor, revert, style, test." >&2
        exit 1
        """;

    private static final String KTOR_ROUTES_CONVENTIONS = """
        plugins {
            id("kotlin-conventions")
            id("org.jetbrains.kotlin.jvm")
        }

        val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
        val ktorCompilerPlugin = "plugin:io.ktor.ktor-compiler-plugin"

        dependencies {
            kotlinCompilerPluginClasspathMain(libs.findLibrary("ktor-compiler-plugin").get())
            implementation(libs.findLibrary("ktor-server-routing-openapi").get())
        }

        kotlin {
            compilerOptions {
                freeCompilerArgs.addAll(
                    "-P",
                    "$ktorCompilerPlugin:openApiEnabled=true",
                    "-P",
                    "$ktorCompilerPlugin:openApiCodeInference=true",
                    "-P",
                    "$ktorCompilerPlugin:openApiOnlyCommented=false",
                )
                freeCompilerArgs.addAll(
                    layout.buildDirectory.map { listOf("-P", "$ktorCompilerPlugin:openApiLogDir=${it.asFile.absolutePath}") },
                )
            }
        }
        """;

    private static final String GITIGNORE = """
        .gradle/
        .kotlin/
        build/
        out/
        .idea/
        *.iml
        .vscode/
        node_modules/
        .svelte-kit/
        .env
        .env.*
        !.env.example
        *.log
        .DS_Store
        """;

    private static final String EDITORCONFIG = """
        root = true

        [*]
        charset = utf-8
        end_of_line = lf
        insert_final_newline = true
        trim_trailing_whitespace = true
        indent_style = space
        indent_size = 4

        [*.{yml,yaml,json}]
        indent_size = 2

        [*.{kt,kts}]
        ktlint_code_style = ktlint_official
        max_line_length = 140

        [*.bat]
        end_of_line = crlf
        """;

    private static final String ENV_KT = """
        package __PACKAGE__

        import java.io.File

        private val localEnv: Map<String, String> by lazy {
            val file = File(".env")
            if (!file.isFile) {
                emptyMap()
            } else {
                file
                    .readLines()
                    .filter { "=" in it && !it.trimStart().startsWith("#") }
                    .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
                    .filterValues { it.isNotEmpty() }
            }
        }

        fun env(name: String): String? = System.getenv(name) ?: localEnv[name]

        fun requireEnv(name: String): String = env(name) ?: error("Set $name in the environment or in .env. See .env.example.")
        """;

    private static final String ERRORS_KT = """
        package __PACKAGE__

        import io.github.nijasc.ktor.svelte.ValidationException
        import io.ktor.http.HttpStatusCode
        import io.ktor.server.application.Application
        import io.ktor.server.application.install
        import io.ktor.server.application.log
        import io.ktor.server.plugins.BadRequestException
        import io.ktor.server.plugins.NotFoundException
        import io.ktor.server.plugins.statuspages.StatusPages
        import io.ktor.server.response.respond
        import kotlinx.serialization.Serializable

        @Serializable
        data class Problem(
            val message: String,
        )

        class ApiException(
            val status: HttpStatusCode,
            override val message: String,
        ) : RuntimeException(message)

        fun Application.configureErrors() {
            install(StatusPages) {
                exception<ApiException> { call, cause ->
                    call.respond(cause.status, Problem(cause.message))
                }
                exception<BadRequestException> { call, _ ->
                    call.respond(HttpStatusCode.BadRequest, Problem("The request is not valid."))
                }
                exception<NotFoundException> { call, _ ->
                    call.respond(HttpStatusCode.NotFound, Problem("That does not exist."))
                }
                exception<Exception> { call, cause ->
                    if (cause is ValidationException) throw cause
                    call.application.log.error("Request failed", cause)
                    call.respond(HttpStatusCode.InternalServerError, Problem("Something went wrong."))
                }
            }
        }
        """;

    private static final String AUTH_KT = """
        package __PACKAGE__

        import io.github.nijasc.ktor.svelte.Validated
        import io.github.nijasc.ktor.svelte.Validator
        import io.ktor.http.HttpStatusCode
        import io.ktor.openapi.JsonSchema
        import io.ktor.server.application.Application
        import io.ktor.server.application.install
        import io.ktor.server.application.log
        import io.ktor.server.auth.Authentication
        import io.ktor.server.auth.authenticate
        import io.ktor.server.auth.principal
        import io.ktor.server.auth.session
        import io.ktor.server.request.receive
        import io.ktor.server.response.respond
        import io.ktor.server.routing.Route
        import io.ktor.server.routing.get
        import io.ktor.server.routing.post
        import io.ktor.server.routing.route
        import io.ktor.server.sessions.SessionTransportTransformerMessageAuthentication
        import io.ktor.server.sessions.Sessions
        import io.ktor.server.sessions.clear
        import io.ktor.server.sessions.cookie
        import io.ktor.server.sessions.sessions
        import io.ktor.server.sessions.set
        import kotlinx.coroutines.Dispatchers
        import kotlinx.coroutines.withContext
        import kotlinx.serialization.Serializable
        import java.security.MessageDigest
        import java.security.SecureRandom
        import java.util.Base64
        import javax.crypto.SecretKeyFactory
        import javax.crypto.spec.PBEKeySpec

        private const val MIN_SECRET_LENGTH = 32
        private const val MIN_PASSWORD_LENGTH = 12
        private const val MAX_PASSWORD_LENGTH = 200
        private const val MAX_USERNAME_LENGTH = 64
        private const val SESSION_SECONDS = 60L * 60 * 24 * 7
        private const val HASH_ITERATIONS = 600_000
        private const val HASH_BITS = 256
        private const val SALT_BYTES = 16

        @Serializable
        data class UserSession(
            val username: String,
        )

        @Serializable
        data class CurrentUser(
            val username: String,
        )

        @Serializable
        data class Credentials(
            @JsonSchema.MaxLength(MAX_USERNAME_LENGTH)
            val username: String,
            @JsonSchema.MinLength(MIN_PASSWORD_LENGTH)
            @JsonSchema.MaxLength(MAX_PASSWORD_LENGTH)
            val password: String,
        ) : Validated {
            override fun Validator.rules() {
                check(::username, username.isNotBlank()) { "Pick a username." }
            }
        }

        interface UserStore {
            suspend fun create(
                username: String,
                passwordHash: String,
            ): Boolean

            suspend fun passwordHash(username: String): String?
        }

        fun Application.configureAuth() {
            val secret = env("SESSION_SECRET") ?: temporarySecret()
            require(secret.length >= MIN_SECRET_LENGTH) { "SESSION_SECRET needs at least $MIN_SECRET_LENGTH characters." }
            install(Sessions) {
                cookie<UserSession>("session") {
                    cookie.path = "/"
                    cookie.httpOnly = true
                    cookie.secure = env("COOKIE_SECURE")?.toBoolean() ?: true
                    cookie.maxAgeInSeconds = SESSION_SECONDS
                    cookie.extensions["SameSite"] = "Lax"
                    transform(SessionTransportTransformerMessageAuthentication(secret.toByteArray()))
                }
            }
            install(Authentication) {
                session<UserSession>("session") {
                    validate { it }
                    challenge { call.respond(HttpStatusCode.Unauthorized, Problem("Sign in first.")) }
                }
            }
        }

        fun Route.authRoutes(users: UserStore) {
            val unknownUserHash = newPasswordHash(randomToken())
            route("/api/auth") {
                post("/register") {
                    val credentials = call.receive<Credentials>()
                    if (!users.create(credentials.username, hashPassword(credentials.password))) {
                        call.respond(HttpStatusCode.Conflict, Problem("That username is taken."))
                        return@post
                    }
                    call.sessions.set(UserSession(credentials.username))
                    call.respond(HttpStatusCode.Created, CurrentUser(credentials.username))
                }
                post("/login") {
                    val credentials = call.receive<Credentials>()
                    val stored = users.passwordHash(credentials.username)
                    val matches = verifyPassword(credentials.password, stored ?: unknownUserHash)
                    if (stored == null || !matches) {
                        call.respond(HttpStatusCode.Unauthorized, Problem("Wrong username or password."))
                        return@post
                    }
                    call.sessions.set(UserSession(credentials.username))
                    call.respond(CurrentUser(credentials.username))
                }
                post("/logout") {
                    call.sessions.clear<UserSession>()
                    call.respond(HttpStatusCode.NoContent)
                }
                authenticate("session") {
                    get("/me") {
                        call.respond(CurrentUser(call.principal<UserSession>()!!.username))
                    }
                }
            }
        }

        private fun Application.temporarySecret(): String {
            log.warn("SESSION_SECRET is not set, so everyone is signed out when the app restarts.")
            return randomToken()
        }

        private fun randomToken(): String {
            val bytes = ByteArray(MIN_SECRET_LENGTH)
            SecureRandom().nextBytes(bytes)
            return Base64.getEncoder().encodeToString(bytes)
        }

        private fun newPasswordHash(password: String): String {
            val salt = ByteArray(SALT_BYTES)
            SecureRandom().nextBytes(salt)
            val encoder = Base64.getEncoder()
            return "$HASH_ITERATIONS:${encoder.encodeToString(salt)}:${encoder.encodeToString(derive(password, salt, HASH_ITERATIONS))}"
        }

        private suspend fun hashPassword(password: String): String = withContext(Dispatchers.Default) { newPasswordHash(password) }

        private suspend fun verifyPassword(
            password: String,
            stored: String,
        ): Boolean =
            withContext(Dispatchers.Default) {
                val (iterations, salt, hash) = stored.split(':')
                val decoder = Base64.getDecoder()
                MessageDigest.isEqual(decoder.decode(hash), derive(password, decoder.decode(salt), iterations.toInt()))
            }

        private fun derive(
            password: String,
            salt: ByteArray,
            iterations: Int,
        ): ByteArray =
            SecretKeyFactory
                .getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, HASH_BITS))
                .encoded
        """;

    private static final String MEMORY_USER_STORE_KT = """
        package __PACKAGE__

        import java.util.concurrent.ConcurrentHashMap

        class MemoryUserStore : UserStore {
            private val users = ConcurrentHashMap<String, String>()

            override suspend fun create(
                username: String,
                passwordHash: String,
            ): Boolean = users.putIfAbsent(username, passwordHash) == null

            override suspend fun passwordHash(username: String): String? = users[username]
        }
        """;

    private static final String DATABASE_USER_STORE_KT = """
        package __PACKAGE__

        import kotlinx.coroutines.Dispatchers
        import kotlinx.coroutines.withContext
        import org.jetbrains.exposed.v1.core.Table
        import org.jetbrains.exposed.v1.core.eq
        import org.jetbrains.exposed.v1.jdbc.insertIgnore
        import org.jetbrains.exposed.v1.jdbc.selectAll
        import org.jetbrains.exposed.v1.jdbc.transactions.transaction

        private const val MAX_USERNAME_COLUMN = 64
        private const val MAX_HASH_COLUMN = 255

        object Users : Table("users") {
            val username = varchar("username", MAX_USERNAME_COLUMN)
            val passwordHash = varchar("password_hash", MAX_HASH_COLUMN)

            override val primaryKey = PrimaryKey(username)
        }

        class DatabaseUserStore : UserStore {
            override suspend fun create(
                username: String,
                passwordHash: String,
            ): Boolean =
                withContext(Dispatchers.IO) {
                    transaction {
                        Users
                            .insertIgnore {
                                it[Users.username] = username
                                it[Users.passwordHash] = passwordHash
                            }.insertedCount > 0
                    }
                }

            override suspend fun passwordHash(username: String): String? =
                withContext(Dispatchers.IO) {
                    transaction {
                        Users
                            .selectAll()
                            .where { Users.username eq username }
                            .singleOrNull()
                            ?.get(Users.passwordHash)
                    }
                }
        }
        """;

    private static final String DATABASE_KT = """
        package __PACKAGE__

        import com.zaxxer.hikari.HikariConfig
        import com.zaxxer.hikari.HikariDataSource
        import io.ktor.http.HttpStatusCode
        import io.ktor.server.application.Application
        import io.ktor.server.application.ApplicationStarted
        import io.ktor.server.application.ApplicationStopped
        import io.ktor.server.response.respond
        import io.ktor.server.routing.Route
        import io.ktor.server.routing.post
        import kotlinx.coroutines.Dispatchers
        import kotlinx.coroutines.withContext
        import kotlinx.serialization.Serializable
        import org.jetbrains.exposed.v1.core.Table
        import org.jetbrains.exposed.v1.jdbc.Database
        import org.jetbrains.exposed.v1.jdbc.SchemaUtils
        import org.jetbrains.exposed.v1.jdbc.insert
        import org.jetbrains.exposed.v1.jdbc.selectAll
        import org.jetbrains.exposed.v1.jdbc.transactions.transaction
        import java.net.URI
        import java.net.URLDecoder

        private const val MAX_POOL_SIZE = 10
        private const val CONNECTION_TIMEOUT_MILLIS = 5_000L

        private data class ConnectionSettings(
            val url: String,
            val user: String,
            val password: String,
        )

        private fun connectionSettings(databaseUrl: String): ConnectionSettings {
            if (databaseUrl.startsWith("jdbc:")) {
                return ConnectionSettings(databaseUrl, requireEnv("POSTGRES_USER"), requireEnv("POSTGRES_PASSWORD"))
            }
            val uri = URI(databaseUrl)
            val credentials =
                uri.rawUserInfo
                    .orEmpty()
                    .split(':', limit = 2)
                    .map { URLDecoder.decode(it, Charsets.UTF_8) }
            val port = if (uri.port == -1) "" else ":${uri.port}"
            val query = uri.rawQuery?.let { "?$it" }.orEmpty()
            return ConnectionSettings(
                "jdbc:postgresql://${uri.host}$port${uri.rawPath}$query",
                credentials.getOrElse(0) { "" },
                credentials.getOrElse(1) { "" },
            )
        }

        object Visits : Table("visits") {
            val id = integer("id").autoIncrement()

            override val primaryKey = PrimaryKey(id)
        }

        @Serializable
        data class VisitCount(
            val visits: Long,
        )

        fun Application.configureDatabase() {
            monitor.subscribe(ApplicationStarted) {
                val settings = connectionSettings(requireEnv("DATABASE_URL"))
                val dataSource =
                    HikariDataSource(
                        HikariConfig().apply {
                            jdbcUrl = settings.url
                            username = settings.user
                            password = settings.password
                            maximumPoolSize = MAX_POOL_SIZE
                            connectionTimeout = CONNECTION_TIMEOUT_MILLIS
                        },
                    )
                monitor.subscribe(ApplicationStopped) { dataSource.close() }
                Database.connect(dataSource)
                transaction { SchemaUtils.create(__TABLES__) }
            }
        }

        fun Route.databaseRoutes() {
            post("/api/visits") {
                val count =
                    withContext(Dispatchers.IO) {
                        transaction {
                            Visits.insert { }
                            Visits.selectAll().count()
                        }
                    }
                call.respond(HttpStatusCode.Created, VisitCount(count))
            }
        }
        """;

    private static final String COMPOSE = """
        services:
          db:
            image: postgres:18-alpine
            restart: unless-stopped
            ports:
              - "127.0.0.1:5432:5432"
            environment:
              POSTGRES_DB: ${POSTGRES_DB}
              POSTGRES_USER: ${POSTGRES_USER}
              POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}
            volumes:
              - db-data:/var/lib/postgresql

        volumes:
          db-data:
        """;

    private static final String DOCKERFILE = """
        FROM eclipse-temurin:21-jdk AS build
        COPY --from=node:24-slim /usr/local/bin/node /usr/local/bin/node
        COPY --from=node:24-slim /usr/local/lib/node_modules /usr/local/lib/node_modules
        RUN ln -s /usr/local/lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm
        __INSTALL_MANAGER__
        WORKDIR /app
        COPY . .
        RUN chmod +x gradlew && ./gradlew buildFatJar --no-daemon --console=plain
        RUN cp __JARS__/*-all.jar /app.jar

        FROM eclipse-temurin:21-jre
        RUN useradd --system --no-create-home app
        COPY --from=build /app.jar /app.jar
        USER app
        ENV PORT=8080
        EXPOSE 8080
        ENTRYPOINT ["java", "-jar", "/app.jar"]
        """;

    private static final String DOCKERIGNORE = """
        .git
        .gradle
        .idea
        .kotlin
        .env
        build
        **/build
        node_modules
        frontend/node_modules
        frontend/.svelte-kit
        frontend/build
        """;

    private static final String WORKFLOW = """
        name: CI

        on:
          push:
            branches: [main]
          pull_request:

        permissions:
          contents: read

        jobs:
          build:
            runs-on: ubuntu-latest
            steps:
              - uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1
              - uses: actions/setup-java@b843ebf9b913146b38da2eaa7aeddf76074ae1ad
                with:
                  distribution: temurin
                  java-version: 21
              - uses: gradle/actions/setup-gradle@8da46b539cd8fe6ab27ca75128919a18d757604c
        __SETUP_MANAGER__
              - run: chmod +x gradlew
              - run: ./gradlew check buildFatJar svelteCheck
              - run: ./gradlew svelteRun --script=lint
        """;

    private static final String ESLINT_CONFIG = """
        import js from '@eslint/js';
        import prettier from 'eslint-config-prettier';
        import svelte from 'eslint-plugin-svelte';
        import globals from 'globals';
        import ts from 'typescript-eslint';
        __KTOR_SVELTE_IMPORT__

        export default ts.config(
            {
                ignores: [
                    'build/',
                    '.svelte-kit/',
                    'src/lib/api/',
                    'src/lib/ktor-svelte/',
                    'vite.config.ts',
                    'src/hooks.ts',
                    'src/hooks.server.ts'
                ]
            },
            js.configs.recommended,
            ...ts.configs.recommended,
            ...svelte.configs.recommended,
            prettier,
            ...svelte.configs.prettier,
        __KTOR_SVELTE_RULES__
            { languageOptions: { globals: { ...globals.browser, ...globals.node } } },
            { files: ['**/*.svelte', '**/*.svelte.ts'], languageOptions: { parserOptions: { parser: ts.parser } } },
            { rules: { 'svelte/no-navigation-without-resolve': 'off' } }
        );
        """;

    private static final String PRETTIER_CONFIG = """
        {
          "tabWidth": 4,
          "printWidth": 120,
          "singleQuote": true,
          "trailingComma": "none",
          "plugins": ["prettier-plugin-svelte"],
          "overrides": [{ "files": "*.svelte", "options": { "parser": "svelte" } }]
        }
        """;

    private static final String PRETTIER_IGNORE = """
        build/
        .svelte-kit/
        node_modules/
        messages/
        src/lib/api/
        src/lib/ktor-svelte/
        vite.config.ts
        src/hooks.ts
        src/hooks.server.ts
        package.json
        bun.lock
        package-lock.json
        pnpm-lock.yaml
        yarn.lock
        """;

    private static final String AUTH_TS = """
        export type User = { username: string };

        type ErrorBody = { message?: string; fields?: Record<string, string[]> };

        async function request(path: string, init: RequestInit = {}): Promise<Response> {
            const response = await fetch(`/api/auth/${path}`, init);
            if (response.ok) return response;
            const body: ErrorBody = await response.json().catch(() => ({}));
            const details = Object.values(body.fields ?? {}).flat();
            throw new Error(details.length > 0 ? details.join(' ') : (body.message ?? 'Something went wrong.'));
        }

        function send(path: string, username: string, password: string): Promise<Response> {
            return request(path, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ username, password })
            });
        }

        export async function signIn(username: string, password: string): Promise<void> {
            await send('login', username, password);
        }

        export async function signUp(username: string, password: string): Promise<void> {
            await send('register', username, password);
        }

        export async function signOut(): Promise<void> {
            await request('logout', { method: 'POST' });
        }

        export async function currentUser(): Promise<User | null> {
            const response = await fetch('/api/auth/me');
            return response.ok ? response.json() : null;
        }
        """;

    private static final String LOGIN_PAGE = """
        <script lang="ts">
            import { goto } from '$app/navigation';
            import { signIn, signUp } from '#lib/auth.ts';
        __LINK__

            let username = $state('');
            let password = $state('');
            let error = $state('');

            async function submit(action: typeof signIn) {
                error = '';
                try {
                    await action(username, password);
                    await goto(link('/account'));
                } catch (failure) {
                    error = failure instanceof Error ? failure.message : 'Something went wrong.';
                }
            }
        </script>

        <main__MAIN__>
            <h1__TITLE__>Sign in</h1>
            <form__FORM__ onsubmit={(event) => { event.preventDefault(); submit(signIn); }}>
                <input__INPUT__ bind:value={username} placeholder="Username" autocomplete="username" required />
                <input__INPUT__ bind:value={password} type="password" placeholder="Password" autocomplete="current-password" required />
                {#if error}<p role="alert">{error}</p>{/if}
                <button__PRIMARY__ type="submit">Sign in</button>
                <button__SECONDARY__ type="button" onclick={() => submit(signUp)}>Create account</button>
            </form>
        </main>
        """;

    private static final String ACCOUNT_PAGE = """
        <script lang="ts">
            import { goto } from '$app/navigation';
            import { onMount } from 'svelte';
            import { currentUser, signOut, type User } from '#lib/auth.ts';
        __LINK__

            let user = $state<User | null>(null);

            onMount(async () => {
                user = await currentUser();
                if (!user) await goto(link('/login'));
            });

            async function leave() {
                await signOut();
                await goto(link('/login'));
            }
        </script>

        <main__MAIN__>
            <h1__TITLE__>Account</h1>
            {#if user}
                <p>Signed in as {user.username}.</p>
                <button__PRIMARY__ onclick={leave}>Sign out</button>
            {/if}
        </main>
        """;

    private static final String LOGBACK =
        "<configuration>\n"
            + "    <appender name=\"STDOUT\" class=\"ch.qos.logback.core.ConsoleAppender\">\n"
            + "        <encoder>\n"
            + "            <pattern>%d{HH:mm:ss.SSS} %-5level %logger{20} %msg%n</pattern>\n"
            + "        </encoder>\n"
            + "    </appender>\n"
            + "    <root level=\"INFO\">\n"
            + "        <appender-ref ref=\"STDOUT\" />\n"
            + "    </root>\n"
            + "</configuration>\n";
}
