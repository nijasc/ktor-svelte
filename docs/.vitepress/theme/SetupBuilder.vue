<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';

const scripts = 'https://raw.githubusercontent.com/nijasc/ktor-svelte/main/scripts';

const projectName = /^[a-zA-Z][a-zA-Z0-9_-]*$/;
const packageName = /^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)*$/;
const localeList = /^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*(,[a-z]{2,3}(-[A-Za-z0-9]{2,8})*)*$/;
const featureList = /^[a-z][a-z0-9]*(,[a-z][a-z0-9]*)*$/;
const aggregateName = /^[A-Z][A-Za-z0-9]*$/;
const releaseVersion = /^(main|\d+\.\d+\.\d+(-[A-Za-z0-9.]+)?)$/;
const reservedFeatures = ['app', 'auth', 'build', 'features', 'frontend', 'gradle', 'platform', 'src'];
const reservedLayerFeatures = ['api', 'app', 'auth', 'bootstrap', 'domain', 'infrastructure'];
const featureModules = ['app', 'features', 'kernel', 'platform'];
const layerModules = ['bootstrap', 'api', 'app', 'infrastructure', 'domain'];
const architectures = ['features', 'layers', 'single'] as const;
type Architecture = (typeof architectures)[number];
const licenses = ['none', 'MIT', 'Apache-2.0', 'BSD-3-Clause', 'MPL-2.0', 'GPL-3.0', 'AGPL-3.0'];

const form = reactive({
    name: 'my-app',
    package: 'com.example.app',
    packageManager: 'auto',
    version: '',
    license: 'none',
    licenseHolder: '',
    generateTs: true,
    daisy: true,
    tailwind: true,
    lucide: true,
    i18n: false,
    locales: 'en,de',
    localeStrategy: 'Cookie',
    auth: false,
    database: false,
    flyway: true,
    exposedTime: true,
    architecture: 'features' as Architecture,
    features: '',
    conventions: false,
    ideaExt: true,
    docker: true,
    githubActions: true,
    releasePlease: false,
    conventionalCommits: false,
    dependabot: false,
    agents: true,
    railway: false,
    deployOn: '',
    deployBranch: 'production',
    git: true,
    liveTemplates: true,
    openIdea: false,
    dryRun: false
});

const aggregates = reactive<Record<string, string>>({});

type ToggleKey = {
    [K in keyof typeof form]: (typeof form)[K] extends boolean ? K : never;
}[keyof typeof form];

type Toggle = { key: ToggleKey; flag: string; label: string; hint: string };

const frontendToggles: Toggle[] = [
    { key: 'generateTs', flag: 'generate-ts', label: 'TypeScript client', hint: 'A typed client generated from your Ktor routes' },
    { key: 'daisy', flag: 'daisy', label: 'DaisyUI', hint: 'Components and themes, includes Tailwind' },
    { key: 'tailwind', flag: 'tailwind', label: 'Tailwind', hint: 'Utility classes, set up from Gradle' },
    { key: 'lucide', flag: 'lucide', label: 'Lucide icons', hint: 'Typed icons on both sides' },
    { key: 'i18n', flag: 'i18n', label: 'Translations', hint: 'Message files and a language switch' }
];

const backendToggles: Toggle[] = [
    { key: 'auth', flag: 'auth', label: 'Sign in', hint: 'Cookie sessions, hashed passwords, login and account pages' },
    { key: 'database', flag: 'database', label: 'Postgres', hint: 'Exposed, HikariCP and a compose.yaml' },
    { key: 'flyway', flag: 'flyway', label: 'Flyway migrations', hint: 'Versioned SQL, and a task that writes the next one' },
    { key: 'exposedTime', flag: 'exposed-time', label: 'Dates and times', hint: 'Exposed timestamp, date and datetime columns' }
];

const architectureToggles: Toggle[] = [
    { key: 'conventions', flag: 'conventions', label: 'Convention plugin', hint: 'build-logic with shared Kotlin and ktlint setup' }
];

const workflowToggles: Toggle[] = [
    { key: 'ideaExt', flag: 'idea-ext', label: 'No package folders', hint: 'Kotlin files directly in src/main/kotlin' },
    { key: 'docker', flag: 'docker', label: 'Dockerfile', hint: 'Multi-stage build, runs as a non-root user' },
    { key: 'githubActions', flag: 'github-actions', label: 'GitHub Actions', hint: 'CI with Actions pinned to commit SHAs' },
    { key: 'releasePlease', flag: 'release-please', label: 'release-please', hint: 'Release pull requests, and version.txt sets the Gradle version' },
    { key: 'conventionalCommits', flag: 'conventional-commits', label: 'Conventional Commits', hint: 'A local commit-msg hook that rejects other messages' },
    { key: 'dependabot', flag: 'dependabot', label: 'Dependabot', hint: 'A weekly pull request each for Gradle, the frontend and Actions' },
    { key: 'railway', flag: 'railway', label: 'Railway', hint: 'Deploys with the infrastructure as code in .railway/railway.ts' },
    { key: 'agents', flag: 'agents', label: 'Agentic usage', hint: 'AGENTS.md, CLAUDE.md and agent permissions, written for this project' },
    { key: 'git', flag: 'git', label: 'Git repository', hint: 'Runs git init' },
    { key: 'liveTemplates', flag: 'live-templates', label: 'Live templates', hint: 'ksget, ksapi and more in IntelliJ and WebStorm' },
    { key: 'openIdea', flag: 'open-idea', label: 'Open in IntelliJ', hint: 'Opens the project when it is ready' },
    { key: 'dryRun', flag: 'dry-run', label: 'Dry run', hint: 'Lists the files and steps without writing anything' }
];

const fallbacks: Record<ToggleKey, () => boolean> = {
    generateTs: () => true,
    daisy: () => true,
    tailwind: () => true,
    lucide: () => true,
    i18n: () => false,
    auth: () => false,
    database: () => false,
    flyway: () => true,
    exposedTime: () => true,
    conventions: () => false,
    ideaExt: () => true,
    docker: () => true,
    githubActions: () => true,
    releasePlease: () => false,
    conventionalCommits: () => releasePleaseOn.value,
    dependabot: () => false,
    agents: () => true,
    railway: () => false,
    git: () => true,
    liveTemplates: () => true,
    openIdea: () => false,
    dryRun: () => false
};

const releasePleaseOn = computed(() => form.githubActions && form.releasePlease);
const modular = computed(() => form.architecture !== 'single');
const layered = computed(() => form.architecture === 'layers');
const touched = new Set<ToggleKey>();

watch(releasePleaseOn, (on) => {
    if (!touched.has('conventionalCommits')) form.conventionalCommits = on;
});

function disabled(key: ToggleKey): string | null {
    if (key === 'tailwind' && form.daisy) return 'Included with DaisyUI';
    if ((key === 'flyway' || key === 'exposedTime') && !form.database) return 'Needs Postgres';
    if (key === 'releasePlease' && !form.githubActions) return 'Needs GitHub Actions';
    if (key === 'conventions' && modular.value) return 'Always on with feature or layer modules';
    if (key === 'docker' && form.railway) return 'Railway builds the Dockerfile';
    return null;
}

const branchName = /^[A-Za-z0-9][A-Za-z0-9._/-]*$/;
const defaultDeployOn = computed(() => (releasePleaseOn.value ? 'release' : 'main'));
const deployOn = computed(() => form.deployOn || defaultDeployOn.value);
const deployMoments = computed(() => [
    { value: 'release', label: releasePleaseOn.value ? 'On each release (recommended with release-please)' : 'On each published release' },
    { value: 'main', label: 'On each push to main' },
    { value: 'branch', label: 'On each push to another branch' }
]);

function set(key: ToggleKey, event: Event) {
    touched.add(key);
    form[key] = (event.target as HTMLInputElement).checked;
}

function checked(key: ToggleKey): boolean {
    if (key === 'tailwind' && form.daisy) return true;
    if (key === 'conventions' && modular.value) return true;
    if (key === 'docker' && form.railway) return true;
    if (disabled(key)) return false;
    return form[key];
}

const noFeatures = computed(() => form.features === '' || form.features === 'none');
const featureNames = computed(() => (!noFeatures.value && featureList.test(form.features) ? form.features.split(',') : []));

function defaultAggregate(feature: string): string {
    const singular = feature.length > 3 && feature.endsWith('s') && !feature.endsWith('ss') ? feature.slice(0, -1) : feature;
    return singular.charAt(0).toUpperCase() + singular.slice(1);
}

function aggregateOf(feature: string): string {
    return aggregates[feature]?.trim() || defaultAggregate(feature);
}

function plural(word: string): string {
    if (/[^aeiouAEIOU]y$/.test(word)) return `${word.slice(0, -1)}ies`;
    if (/(s|x|z|ch|sh)$/.test(word)) return `${word}es`;
    return `${word}s`;
}

const steps = ['Project', 'Frontend', 'Backend', 'Architecture', 'Workflow', 'Command'];
const step = ref(0);

const stepErrors = computed<string[][]>(() => {
    const project: string[] = [];
    if (!projectName.test(form.name)) project.push('The project name may use letters, digits, dashes and underscores, and starts with a letter.');
    else if (modular.value && (layered.value ? layerModules : featureModules).includes(form.name.toLowerCase().replace(/[-_]/g, ''))) {
        project.push(`With ${layered.value ? 'layer' : 'feature'} modules the project cannot be called ${form.name}, because it has a module of that name.`);
    }
    if (!packageName.test(form.package)) project.push('Use a Kotlin package such as com.example.app.');
    if (form.version && !releaseVersion.test(form.version)) project.push('Leave the ktor-svelte version empty for the latest release, or use main or a release such as 1.2.3.');
    if (form.license !== 'none' && /[[\]]/.test(form.licenseHolder)) project.push('The copyright holder cannot contain square brackets.');
    const frontend: string[] = [];
    if (form.i18n && !localeList.test(form.locales)) frontend.push('Use language tags such as en,de,pt-BR, the default first.');
    const architecture: string[] = [];
    if (modular.value && !noFeatures.value) {
        if (!featureList.test(form.features)) {
            architecture.push('Write the features in lowercase letters and digits, separated by commas, such as catalog,orders, or leave it empty for none.');
        } else {
            const names = featureNames.value;
            if (new Set(names).size !== names.length) architecture.push('Each feature needs its own name.');
            const reserved = names.filter((name) => (layered.value ? reservedLayerFeatures : reservedFeatures).includes(name));
            if (reserved.length) architecture.push(`A feature cannot be called ${reserved.join(' or ')}.`);
            if (reserved.includes('auth')) architecture.push('Sign in is its own feature when you add it.');
            const chosen = names.map(aggregateOf);
            if (chosen.some((name) => !aggregateName.test(name))) architecture.push('Aggregates are class names, such as Order.');
            if (new Set(chosen).size !== chosen.length) architecture.push('Two features cannot have aggregates with the same name.');
            if (form.auth && chosen.includes('User')) architecture.push('The auth feature already has a User. Pick another aggregate.');
        }
    }
    const workflow: string[] = [];
    if (form.railway && deployOn.value === 'branch' && !branchName.test(form.deployBranch)) workflow.push('Use a branch name such as production.');
    return [project, frontend, [], architecture, workflow, []];
});

const allErrors = computed(() => stepErrors.value.flat());

function go(target: number) {
    if (target < 0 || target >= steps.length) return;
    if (target > step.value && stepErrors.value.slice(0, target).some((errors) => errors.length)) {
        step.value = stepErrors.value.findIndex((errors) => errors.length);
        return;
    }
    step.value = target;
}

const flags = computed(() => {
    const result = ['--yes', `--name=${form.name}`];
    if (form.package !== 'com.example.app') result.push(`--package=${form.package}`);
    if (form.packageManager !== 'auto') result.push(`--package-manager=${form.packageManager}`);
    if (form.version) result.push(`--version=${form.version}`);
    if (form.license !== 'none') {
        result.push(`--license=${form.license}`);
        if (form.licenseHolder) result.push(`--license-holder=${form.licenseHolder}`);
    }
    const add = (toggle: Toggle) => {
        if (disabled(toggle.key)) return;
        const value = form[toggle.key];
        if (value !== fallbacks[toggle.key]()) result.push(value ? `--${toggle.flag}` : `--no-${toggle.flag}`);
    };
    frontendToggles.forEach(add);
    if (form.i18n) {
        if (form.locales !== 'en,de') result.push(`--locales=${form.locales}`);
        if (form.localeStrategy !== 'Cookie') result.push(`--locale-strategy=${form.localeStrategy}`);
    }
    backendToggles.forEach(add);
    if (form.architecture !== 'features') result.push(`--architecture=${form.architecture}`);
    if (modular.value && featureNames.value.length) {
        result.push(`--features=${form.features}`);
        for (const feature of featureNames.value) {
            const aggregate = aggregateOf(feature);
            if (aggregate !== defaultAggregate(feature)) result.push(`--aggregate-${feature}=${aggregate}`);
        }
    }
    architectureToggles.forEach(add);
    workflowToggles.forEach(add);
    if (form.railway) {
        if (deployOn.value !== defaultDeployOn.value) result.push(`--deploy-on=${deployOn.value}`);
        if (deployOn.value === 'branch' && form.deployBranch !== 'production') result.push(`--deploy-branch=${form.deployBranch}`);
    }
    return result;
});

const summary = computed(() => {
    const items: string[] = [];
    const on = (key: ToggleKey) => checked(key);
    items.push(`${form.name}, package ${form.package}, ${form.packageManager === 'auto' ? 'first package manager found' : form.packageManager}`);
    items.push(form.version === 'main' ? 'ktor-svelte from the main branch snapshot' : `ktor-svelte ${form.version || 'latest release'}`);
    items.push(form.license === 'none' ? 'No license, all rights reserved' : `${form.license} license${form.licenseHolder ? `, copyright ${form.licenseHolder}` : ''}`);
    const frontend = frontendToggles.filter((toggle) => on(toggle.key)).map((toggle) => toggle.label);
    items.push(`Frontend: ${frontend.length ? frontend.join(', ') : 'plain SvelteKit'}${form.i18n ? ` (${form.locales}, by ${form.localeStrategy === 'Cookie' ? 'cookie' : 'URL prefix'})` : ''}`);
    const backend = backendToggles.filter((toggle) => on(toggle.key)).map((toggle) => toggle.label);
    items.push(`Backend: ${backend.length ? backend.join(', ') : 'Ktor with JSON and typed errors'}`);
    const features = [...featureNames.value.map((feature) => `${feature} (${aggregateOf(feature)})`), ...(form.auth ? ['auth'] : [])].join(', ');
    if (form.architecture === 'features') {
        items.push(
            features
                ? `Hexagonal feature modules: ${features}, each split into domain, application and adapters modules, with app, kernel, platform and a convention plugin in build-logic`
                : 'Hexagonal modules app, kernel and platform with a convention plugin in build-logic, and no features yet'
        );
    } else if (form.architecture === 'layers') {
        items.push(`Layer modules bootstrap, api, app, infrastructure and domain with a convention plugin in build-logic, ${features ? `and a package per feature: ${features}` : 'and no features yet'}`);
    } else {
        items.push(`One module${form.conventions ? ', with a convention plugin in build-logic' : ''}`);
    }
    const workflow = workflowToggles.filter((toggle) => on(toggle.key)).map((toggle) => toggle.label);
    items.push(`Workflow: ${workflow.length ? workflow.join(', ') : 'nothing extra'}`);
    if (form.railway) {
        const moment = deployOn.value === 'branch' ? `each push to ${form.deployBranch}` : deployOn.value === 'release' ? 'each release' : 'each push to main';
        items.push(`Deploys to Railway on ${moment}`);
    }
    return items;
});

const unixCommand = computed(() => {
    const quoted = flags.value.map((flag) => (/^[A-Za-z0-9_=.,/:@+-]+$/.test(flag) ? flag : `'${flag.replace(/'/g, `'\\''`)}'`));
    return `curl -fsSL ${scripts}/setup.sh | sh -s -- ${quoted.join(' ')}`;
});

const windowsCommand = computed(() => {
    const quoted = flags.value.map((flag) => (/[,;'\s]/.test(flag) ? `'${flag.replace(/'/g, "''")}'` : flag));
    return `powershell -c "& ([scriptblock]::Create((irm ${scripts}/setup.ps1))) ${quoted.join(' ')}"`;
});

const createdFiles = computed(() => {
    const licensed = form.license !== 'none' ? ['LICENSE'] : [];
    const files = [
        ...licensed,
        'build.gradle.kts',
        'settings.gradle.kts',
        'gradle.properties',
        'gradle/libs.versions.toml',
        'gradle/wrapper/gradle-wrapper.jar',
        'gradle/wrapper/gradle-wrapper.properties',
        'gradlew',
        'gradlew.bat',
        '.gitignore',
        '.editorconfig',
        '.env.example',
        'README.md',
        '.run/',
        'frontend/package.json',
        'frontend/vite.config.ts',
        'frontend/eslint.config.js',
        'frontend/.prettierrc',
        'frontend/src/routes/+page.svelte',
        'frontend/src/lib/ktor-svelte/'
    ];
    const on = (key: ToggleKey) => checked(key);
    const flat = on('ideaExt');
    const starter = layered.value ? 'bootstrap' : 'app';
    const resources = modular.value ? `${starter}/src/main/resources` : 'src/main/resources';
    files.push(`${resources}/logback.xml`);
    const kotlin = (module: string, modulePackage: string, layer: string, test = false) => {
        const relative = flat ? layer : [modulePackage, layer].filter((part) => part !== '').join('.');
        const root = `${module}/src/${test ? 'test' : 'main'}/kotlin`;
        return relative ? `${root}/${relative.replace(/\./g, '/')}` : root;
    };
    if (layered.value) {
        const inLayer = (module: string, feature = '', test = false) => kotlin(module, `${form.package}.${module}`, feature, test);
        files.push(...layerModules.map((module) => `${module}/build.gradle.kts`));
        const app = kotlin(starter, form.package, '');
        const appTest = kotlin(starter, form.package, '', true);
        files.push(`${app}/Application.kt`, `${app}/Wiring.kt`, `${app}/Env.kt`, `${app}/Settings.kt`, `${appTest}/ApplicationTest.kt`, `${appTest}/ArchitectureTest.kt`);
        files.push(`${inLayer('domain')}/DomainException.kt`);
        if (on('auth')) files.push(`${inLayer('domain')}/UserId.kt`);
        files.push(`${inLayer('api')}/Errors.kt`);
        if (on('auth')) files.push(`${inLayer('api')}/Sessions.kt`);
        if (on('database')) files.push(`${inLayer('infrastructure')}/Database.kt`);
        for (const feature of featureNames.value) {
            const aggregate = aggregateOf(feature);
            const port = plural(aggregate);
            const domain = inLayer('domain', feature);
            const useCases = inLayer('app', feature);
            const infrastructure = inLayer('infrastructure', feature);
            const contracts = inLayer('infrastructure', feature, true);
            files.push(`${domain}/${aggregate}.kt`, `${domain}/${port}.kt`, `${useCases}/Create${aggregate}.kt`, `${useCases}/List${port}.kt`);
            files.push(`${inLayer('api', feature)}/${aggregate}Routes.kt`, `${infrastructure}/InMemory${port}.kt`);
            if (on('database')) files.push(`${infrastructure}/Exposed${port}.kt`);
            files.push(`${inLayer('app', feature, true)}/Create${aggregate}Test.kt`);
            files.push(`${contracts}/${port}Contract.kt`, `${contracts}/InMemory${port}Test.kt`);
            if (on('database')) files.push(`${contracts}/Exposed${port}Test.kt`);
            files.push(`frontend/src/routes/${feature}/+page.svelte`);
        }
        if (on('auth')) {
            const domain = inLayer('domain', 'auth');
            const useCases = inLayer('app', 'auth');
            const infrastructure = inLayer('infrastructure', 'auth');
            const contracts = inLayer('infrastructure', 'auth', true);
            files.push(`${domain}/User.kt`, `${domain}/Users.kt`, `${domain}/PasswordHasher.kt`, `${useCases}/RegisterUser.kt`, `${useCases}/SignIn.kt`);
            files.push(`${inLayer('api', 'auth')}/AuthRoutes.kt`, `${infrastructure}/Pbkdf2PasswordHasher.kt`, `${infrastructure}/InMemoryUsers.kt`);
            if (on('database')) files.push(`${infrastructure}/ExposedUsers.kt`);
            files.push(`${inLayer('app', 'auth', true)}/SignInTest.kt`);
            files.push(`${contracts}/UsersContract.kt`, `${contracts}/InMemoryUsersTest.kt`);
            if (on('database')) files.push(`${contracts}/ExposedUsersTest.kt`);
        }
    } else if (modular.value) {
        const layer = (feature: string, base: string, name: string, test = false) => {
            const [module, ...rest] = name.split('.');
            return kotlin(`${feature}/${module}`, `${base}.${module}`, rest.join('.'), test);
        };
        const layerBuilds = (feature: string) => ['domain', 'application', 'adapters'].map((module) => `${feature}/${module}/build.gradle.kts`);
        const app = kotlin('app', form.package, '');
        const appTest = kotlin('app', form.package, '', true);
        files.push('app/build.gradle.kts', `${app}/Application.kt`, `${app}/Wiring.kt`, `${appTest}/ApplicationTest.kt`, `${appTest}/ArchitectureTest.kt`);
        const kernel = kotlin('kernel', `${form.package}.kernel`, '');
        files.push('kernel/build.gradle.kts', `${kernel}/DomainException.kt`);
        if (on('auth')) files.push(`${kernel}/UserId.kt`);
        const platform = kotlin('platform', `${form.package}.platform`, '');
        files.push('platform/build.gradle.kts', `${platform}/Env.kt`, `${platform}/Settings.kt`, `${platform}/Errors.kt`);
        if (on('database')) files.push(`${platform}/Database.kt`);
        if (on('auth')) files.push(`${platform}/Sessions.kt`);
        for (const feature of featureNames.value) {
            const module = `features/${feature}`;
            const base = `${form.package}.${feature}`;
            const aggregate = aggregateOf(feature);
            const port = plural(aggregate);
            const application = layer(module, base, 'application');
            const persistence = layer(module, base, 'adapters.persistence');
            files.push(...layerBuilds(module), `${layer(module, base, 'domain')}/${aggregate}.kt`);
            files.push(`${application}/${port}.kt`, `${application}/Create${aggregate}.kt`, `${application}/List${port}.kt`);
            files.push(`${layer(module, base, 'adapters.web')}/${aggregate}Routes.kt`, `${persistence}/InMemory${port}.kt`);
            if (on('database')) files.push(`${persistence}/Exposed${port}.kt`);
            files.push(`${layer(module, base, 'application', true)}/Create${aggregate}Test.kt`);
            const contracts = layer(module, base, 'adapters.persistence', true);
            files.push(`${contracts}/${port}Contract.kt`, `${contracts}/InMemory${port}Test.kt`);
            if (on('database')) files.push(`${contracts}/Exposed${port}Test.kt`);
            files.push(`frontend/src/routes/${feature}/+page.svelte`);
        }
        if (on('auth')) {
            const module = 'features/auth';
            const base = `${form.package}.auth`;
            const application = layer(module, base, 'application');
            const persistence = layer(module, base, 'adapters.persistence');
            files.push(...layerBuilds(module), `${layer(module, base, 'domain')}/User.kt`);
            files.push(`${application}/Users.kt`, `${application}/PasswordHasher.kt`, `${application}/RegisterUser.kt`, `${application}/SignIn.kt`);
            files.push(`${layer(module, base, 'adapters.web')}/AuthRoutes.kt`, `${layer(module, base, 'adapters.security')}/Pbkdf2PasswordHasher.kt`);
            files.push(`${persistence}/InMemoryUsers.kt`);
            if (on('database')) files.push(`${persistence}/ExposedUsers.kt`);
            files.push(`${layer(module, base, 'application', true)}/SignInTest.kt`);
            const contracts = layer(module, base, 'adapters.persistence', true);
            files.push(`${contracts}/UsersContract.kt`, `${contracts}/InMemoryUsersTest.kt`);
            if (on('database')) files.push(`${contracts}/ExposedUsersTest.kt`);
        }
    } else {
        const source = flat ? 'src/main/kotlin' : `src/main/kotlin/${form.package.replace(/\./g, '/')}`;
        files.push(`${source}/Application.kt`, `${source}/Env.kt`, `${source}/Errors.kt`);
        if (on('auth')) files.push(`${source}/Auth.kt`, `${source}/${on('database') ? 'DatabaseUserStore.kt' : 'MemoryUserStore.kt'}`);
        if (on('database')) files.push(`${source}/Database.kt`);
    }
    if (on('auth')) files.push('frontend/src/lib/auth.ts', 'frontend/src/routes/login/+page.svelte', 'frontend/src/routes/account/+page.svelte');
    if (on('database')) files.push('compose.yaml');
    if (on('auth') || on('database')) files.push('.env');
    if (on('flyway') && (!modular.value || featureNames.value.length || on('auth'))) files.push(`${resources}/db/migration/V1__create_tables.sql`);
    if (on('agents')) files.push('AGENTS.md', 'CLAUDE.md', '.claude/settings.json');
    if (on('generateTs')) files.push('frontend/src/lib/api/');
    if (on('i18n') && localeList.test(form.locales)) form.locales.split(',').forEach((locale) => files.push(`frontend/messages/${locale}.json`));
    if (on('docker')) files.push('Dockerfile', '.dockerignore');
    if (on('railway')) files.push('.railway/railway.ts', 'package.json', '.github/workflows/railway-config.yml', '.github/workflows/deploy.yml');
    if (on('githubActions')) files.push('.github/workflows/ci.yml');
    if (releasePleaseOn.value) files.push('.github/workflows/release.yml', 'release-please-config.json', '.release-please-manifest.json', 'version.txt');
    if (on('conventionalCommits')) files.push('.githooks/commit-msg', '.gitattributes');
    if (on('dependabot')) files.push('.github/dependabot.yml');
    if (on('conventions')) {
        files.push('build-logic/settings.gradle.kts', 'build-logic/build.gradle.kts', 'build-logic/src/main/kotlin/kotlin-conventions.gradle.kts');
        if (modular.value) files.push('build-logic/src/main/kotlin/ktor-routes-conventions.gradle.kts');
    }
    return files;
});

type TreeNode = { name: string; path: string; folder: boolean; children: Map<string, TreeNode> };
type TreeRow = { name: string; path: string; folder: boolean; expandable: boolean; depth: number };

const tree = computed(() => {
    const root: TreeNode = { name: '', path: '', folder: true, children: new Map() };
    for (const file of createdFiles.value) {
        const parts = file.split('/').filter((part) => part !== '');
        let node = root;
        parts.forEach((part, index) => {
            const folder = index < parts.length - 1 || file.endsWith('/');
            if (!node.children.has(part)) node.children.set(part, { name: part, path: parts.slice(0, index + 1).join('/'), folder, children: new Map() });
            node = node.children.get(part) as TreeNode;
        });
    }
    return root;
});

function sortedChildren(node: TreeNode): TreeNode[] {
    return [...node.children.values()].sort((left, right) => {
        if (left.folder !== right.folder) return left.folder ? -1 : 1;
        return left.name.localeCompare(right.name);
    });
}

const allTreePaths = computed(() => {
    const paths: string[] = [];
    const walk = (node: TreeNode) => {
        for (const child of node.children.values()) {
            paths.push(child.path);
            walk(child);
        }
    };
    walk(tree.value);
    return paths;
});

const folderOverrides = reactive(new Map<string, boolean>());

function collapsedByDefault(path: string): boolean {
    return /^(frontend|gradle)\/[^/]+$/.test(path);
}

function isCollapsed(path: string): boolean {
    return folderOverrides.get(path) ?? collapsedByDefault(path);
}

function toggleFolder(path: string) {
    folderOverrides.set(path, !isCollapsed(path));
}

function compacted(node: TreeNode): { tail: TreeNode; label: string } {
    let tail = node;
    let label = node.name;
    while (tail.folder && tail.children.size === 1) {
        const [only] = tail.children.values();
        if (!only.folder) break;
        tail = only;
        label = `${label}/${only.name}`;
    }
    return { tail, label };
}

const treeRows = computed(() => {
    const rows: TreeRow[] = [];
    const walk = (node: TreeNode, depth: number) => {
        for (const child of sortedChildren(node)) {
            const { tail, label } = child.folder ? compacted(child) : { tail: child, label: child.name };
            const expandable = tail.folder && tail.children.size > 0;
            rows.push({ name: label, path: tail.path, folder: tail.folder, expandable, depth });
            if (expandable && !isCollapsed(tail.path)) walk(tail, depth + 1);
        }
    };
    walk(tree.value, 0);
    return rows;
});

const freshPaths = ref(new Set<string>());
const fileDelta = ref({ added: 0, removed: 0 });
let freshTimer: ReturnType<typeof setTimeout> | undefined;

watch(allTreePaths, (current, previous) => {
    const before = new Set(previous);
    const added = current.filter((path) => !before.has(path));
    if (!added.length) return;
    freshPaths.value = new Set(added);
    clearTimeout(freshTimer);
    freshTimer = setTimeout(() => (freshPaths.value = new Set()), 1600);
});

let deltaTimer: ReturnType<typeof setTimeout> | undefined;

watch(createdFiles, (current, previous) => {
    const before = new Set(previous);
    const now = new Set(current);
    const added = current.filter((path) => !before.has(path)).length;
    const removed = previous.filter((path) => !now.has(path)).length;
    if (!added && !removed) return;
    fileDelta.value = { added, removed };
    clearTimeout(deltaTimer);
    deltaTimer = setTimeout(() => (fileDelta.value = { added: 0, removed: 0 }), 1600);
});

const deltaText = computed(() => {
    const parts = [];
    if (fileDelta.value.added) parts.push(`+${fileDelta.value.added}`);
    if (fileDelta.value.removed) parts.push(`-${fileDelta.value.removed}`);
    return parts.join(' ');
});

const fileHints: Record<string, string> = {
    'Application.kt': 'Starts Ktor, installs ktor-svelte and registers the routes',
    'Wiring.kt': 'Picks an adapter for every port and builds the use cases',
    'Settings.kt': 'Reads every setting once at start',
    'Env.kt': 'Reads the environment, then .env',
    'Errors.kt': 'Turns exceptions into JSON problems',
    'Sessions.kt': 'The session cookie and call.userId()',
    'Database.kt': 'Connection pool and dbQuery',
    'DomainException.kt': 'Invalid, NotFound, Conflict and Forbidden',
    'ApplicationTest.kt': 'Runs the whole app with Wiring.inMemory()',
    'ArchitectureTest.kt': 'Checks the layer rules with Konsist',
    'libs.versions.toml': 'Every version',
    'kotlin-conventions.gradle.kts': 'Kotlin and ktlint setup for every module',
    'ktor-routes-conventions.gradle.kts': 'Ktor compiler plugin for modules with routes',
    'V1__create_tables.sql': 'The first Flyway migration',
    'compose.yaml': 'Postgres for development',
    '.env.example': 'Every setting the app reads',
    'AGENTS.md': 'The guide for coding agents'
};

function hintOf(row: TreeRow): string | undefined {
    if (row.folder) return undefined;
    const starterBuild = `${layered.value ? 'bootstrap' : 'app'}/build.gradle.kts`;
    if (modular.value && row.path === starterBuild) return 'Plugins and the svelte { } settings';
    return fileHints[row.name];
}

function rowTitle(row: TreeRow): string {
    const path = row.folder ? `${row.path}/` : row.path;
    const hint = hintOf(row);
    return hint ? `${path}\n${hint}` : path;
}

const treeCopyText = computed(() => {
    const lines = [`${form.name}/`];
    const walk = (node: TreeNode, depth: number) => {
        for (const child of sortedChildren(node)) {
            lines.push(`${'  '.repeat(depth)}${child.name}${child.folder ? '/' : ''}`);
            walk(child, depth + 1);
        }
    };
    walk(tree.value, 1);
    return lines.join('\n');
});

function isFresh(row: TreeRow): boolean {
    if (freshPaths.value.has(row.path)) return true;
    return row.expandable && isCollapsed(row.path) && [...freshPaths.value].some((path) => path.startsWith(`${row.path}/`));
}

const structureOpen = ref(false);

const SHARE_PARAM = 'setup';
const DEFAULT_FLAGS = '--yes --name=my-app';
const allToggles = [...frontendToggles, ...backendToggles, ...architectureToggles, ...workflowToggles];

function applyFlags(list: string[]) {
    for (const flag of list) {
        if (!flag.startsWith('--')) continue;
        const [name, ...parts] = flag.slice(2).split('=');
        const value = parts.join('=');
        if (name === 'name') form.name = value;
        else if (name === 'package') form.package = value;
        else if (name === 'package-manager') form.packageManager = value;
        else if (name === 'version') form.version = value;
        else if (name === 'license') form.license = value;
        else if (name === 'license-holder') form.licenseHolder = value;
        else if (name === 'locales') form.locales = value;
        else if (name === 'locale-strategy') form.localeStrategy = value;
        else if (name === 'architecture') {
            if ((architectures as readonly string[]).includes(value)) form.architecture = value as Architecture;
        } else if (name === 'features') form.features = value === 'none' ? '' : value;
        else if (name === 'contexts') {
            if (!list.some((item) => item.startsWith('--features='))) form.features = value === 'none' ? '' : value;
        } else if (name === 'deploy-on') form.deployOn = value;
        else if (name === 'deploy-branch') form.deployBranch = value;
        else if (name === 'hexagonal' || name === 'no-hexagonal') {
            if (!list.some((item) => item.startsWith('--architecture='))) form.architecture = name === 'no-hexagonal' || value === 'false' ? 'single' : 'features';
        }
        else if (name.startsWith('aggregate-')) aggregates[name.slice('aggregate-'.length)] = value;
        else {
            const negative = name.startsWith('no-');
            const toggle = allToggles.find((item) => item.flag === (negative ? name.slice(3) : name));
            if (!toggle) continue;
            touched.add(toggle.key);
            form[toggle.key] = !negative;
        }
    }
}

const shareLink = computed(() => {
    if (typeof window === 'undefined') return '';
    const url = new URL(window.location.href);
    url.searchParams.set(SHARE_PARAM, flags.value.join(' '));
    url.hash = 'build-the-command';
    return url.toString();
});

onMounted(() => {
    const shared = new URLSearchParams(window.location.search).get(SHARE_PARAM);
    if (shared) {
        applyFlags(shared.split(/ (?=--)/));
        go(steps.length - 1);
    }
    watch(flags, (current) => {
        const url = new URL(window.location.href);
        const joined = current.join(' ');
        if (joined === DEFAULT_FLAGS) url.searchParams.delete(SHARE_PARAM);
        else url.searchParams.set(SHARE_PARAM, joined);
        window.history.replaceState(window.history.state, '', url);
    });
});

const copied = ref('');

async function copy(which: string, text: string) {
    try {
        await navigator.clipboard.writeText(text);
        copied.value = which;
        setTimeout(() => (copied.value = ''), 1500);
    } catch {
        copied.value = '';
    }
}
</script>

<template>
    <div class="setup-wizard">
        <ol class="stepper">
            <li v-for="(title, index) in steps" :key="title">
                <button
                    type="button"
                    :class="{ active: index === step, done: index < step, invalid: stepErrors[index].length > 0 }"
                    :aria-current="index === step ? 'step' : undefined"
                    @click="go(index)"
                >
                    <span class="number">{{ index + 1 }}</span>
                    <span class="title">{{ title }}</span>
                </button>
            </li>
        </ol>

        <section class="panel">
            <template v-if="step === 0">
                <h3>Name your project</h3>
                <p class="lead">The folder, the Gradle project and the JAR get this name.</p>
                <div class="fields">
                    <label>
                        <span>Project name</span>
                        <input v-model.trim="form.name" spellcheck="false" />
                    </label>
                    <label>
                        <span>Kotlin package</span>
                        <input v-model.trim="form.package" spellcheck="false" />
                    </label>
                    <label>
                        <span>Package manager</span>
                        <select v-model="form.packageManager">
                            <option value="auto">First one installed</option>
                            <option value="bun">Bun</option>
                            <option value="pnpm">pnpm</option>
                            <option value="npm">npm</option>
                            <option value="yarn">Yarn</option>
                        </select>
                    </label>
                    <label>
                        <span>ktor-svelte version</span>
                        <input v-model.trim="form.version" placeholder="latest" spellcheck="false" />
                    </label>
                    <label>
                        <span>License</span>
                        <select v-model="form.license">
                            <option v-for="license in licenses" :key="license" :value="license">{{ license === 'none' ? 'None, all rights reserved' : license }}</option>
                        </select>
                    </label>
                    <label v-if="form.license !== 'none'">
                        <span>Copyright holder</span>
                        <input v-model.trim="form.licenseHolder" placeholder="Your git user name" spellcheck="false" />
                    </label>
                </div>
            </template>

            <template v-else-if="step === 1">
                <h3>Pick the frontend</h3>
                <p class="lead">Everything here is configured in Gradle, so Kotlin and TypeScript agree on it.</p>
                <div class="cards">
                    <label v-for="toggle in frontendToggles" :key="toggle.key" class="card" :class="{ on: checked(toggle.key), muted: disabled(toggle.key) }">
                        <input type="checkbox" :disabled="!!disabled(toggle.key)" :checked="checked(toggle.key)" @change="set(toggle.key, $event)" />
                        <span class="card-label">{{ toggle.label }}</span>
                        <span class="card-hint">{{ disabled(toggle.key) ?? toggle.hint }}</span>
                    </label>
                </div>
                <div v-if="form.i18n" class="fields nested">
                    <label>
                        <span>Languages, default first</span>
                        <input v-model.trim="form.locales" spellcheck="false" />
                    </label>
                    <label>
                        <span>Language from</span>
                        <select v-model="form.localeStrategy">
                            <option value="Cookie">A cookie</option>
                            <option value="UrlPrefix">The URL, such as /de/about</option>
                        </select>
                    </label>
                </div>
            </template>

            <template v-else-if="step === 2">
                <h3>Pick the backend</h3>
                <p class="lead">Every project gets JSON, typed error responses and a <code>.env</code> reader.</p>
                <div class="cards">
                    <label v-for="toggle in backendToggles" :key="toggle.key" class="card" :class="{ on: checked(toggle.key), muted: disabled(toggle.key) }">
                        <input type="checkbox" :disabled="!!disabled(toggle.key)" :checked="checked(toggle.key)" @change="set(toggle.key, $event)" />
                        <span class="card-label">{{ toggle.label }}</span>
                        <span class="card-hint">{{ disabled(toggle.key) ?? toggle.hint }}</span>
                    </label>
                </div>
            </template>

            <template v-else-if="step === 3">
                <h3>Shape the architecture</h3>
                <p class="lead">Keep one module, split the backend into layer modules, or into feature modules built as hexagons.</p>
                <div class="choices">
                    <label class="choice" :class="{ on: form.architecture === 'single' }">
                        <input v-model="form.architecture" type="radio" value="single" />
                        <span class="card-label">One module</span>
                        <span class="card-hint">All Kotlin code in <code>src/main/kotlin</code>. The quickest start.</span>
                    </label>
                    <label class="choice" :class="{ on: form.architecture === 'layers' }">
                        <input v-model="form.architecture" type="radio" value="layers" />
                        <span class="card-label">Layer modules</span>
                        <span class="card-hint">For mid-sized apps: <code>bootstrap</code>, <code>api</code>, <code>app</code>, <code>infrastructure</code> and <code>domain</code>, with a package per feature in each.</span>
                    </label>
                    <label class="choice" :class="{ on: form.architecture === 'features' }">
                        <input v-model="form.architecture" type="radio" value="features" />
                        <span class="card-label">Hexagonal modules</span>
                        <span class="card-hint">Hexagonal feature modules: <code>app</code>, <code>kernel</code>, <code>platform</code> and <code>domain</code>, <code>application</code> and <code>adapters</code> modules per feature, with use cases, ports and adapters.</span>
                    </label>
                </div>
                <template v-if="modular">
                    <div class="fields nested">
                        <label>
                            <span>Features, comma separated, or none</span>
                            <input v-model.trim="form.features" placeholder="none" spellcheck="false" />
                        </label>
                    </div>
                    <div v-if="featureNames.length" class="fields nested">
                        <label v-for="feature in featureNames" :key="feature">
                            <span>Main aggregate of {{ feature }}, optional</span>
                            <input v-model.trim="aggregates[feature]" :placeholder="defaultAggregate(feature)" spellcheck="false" />
                        </label>
                    </div>
                </template>
                <div class="cards nested">
                    <label v-for="toggle in architectureToggles" :key="toggle.key" class="card" :class="{ on: checked(toggle.key), muted: disabled(toggle.key) }">
                        <input type="checkbox" :disabled="!!disabled(toggle.key)" :checked="checked(toggle.key)" @change="set(toggle.key, $event)" />
                        <span class="card-label">{{ toggle.label }}</span>
                        <span class="card-hint">{{ disabled(toggle.key) ?? toggle.hint }}</span>
                    </label>
                </div>
            </template>

            <template v-else-if="step === 4">
                <h3>Set up the workflow</h3>
                <p class="lead">Tooling around the code: containers, CI, releases and your IDE.</p>
                <div class="cards">
                    <label v-for="toggle in workflowToggles" :key="toggle.key" class="card" :class="{ on: checked(toggle.key), muted: disabled(toggle.key) }">
                        <input type="checkbox" :disabled="!!disabled(toggle.key)" :checked="checked(toggle.key)" @change="set(toggle.key, $event)" />
                        <span class="card-label">{{ toggle.label }}</span>
                        <span class="card-hint">{{ disabled(toggle.key) ?? toggle.hint }}</span>
                    </label>
                </div>
                <div v-if="form.railway" class="fields nested">
                    <label>
                        <span>Deploy to Railway</span>
                        <select :value="deployOn" @change="form.deployOn = ($event.target as HTMLSelectElement).value">
                            <option v-for="moment in deployMoments" :key="moment.value" :value="moment.value">{{ moment.label }}</option>
                        </select>
                    </label>
                    <label v-if="deployOn === 'branch'">
                        <span>Branch that deploys</span>
                        <input v-model.trim="form.deployBranch" spellcheck="false" />
                    </label>
                </div>
            </template>

            <template v-else>
                <h3>Run it</h3>
                <ul v-if="allErrors.length" class="errors" role="alert">
                    <li v-for="error in allErrors" :key="error">{{ error }}</li>
                </ul>
                <template v-else>
                    <ul class="summary">
                        <li v-for="item in summary" :key="item">{{ item }}</li>
                    </ul>
                    <div class="command-head share">
                        <span>A link to these answers, to share with your team</span>
                        <button type="button" @click="copy('link', shareLink)">{{ copied === 'link' ? 'Copied' : 'Copy link' }}</button>
                    </div>
                    <div class="command">
                        <div class="command-head">
                            <span>macOS and Linux</span>
                            <button type="button" @click="copy('unix', unixCommand)">{{ copied === 'unix' ? 'Copied' : 'Copy' }}</button>
                        </div>
                        <pre><code>{{ unixCommand }}</code></pre>
                    </div>
                    <div class="command">
                        <div class="command-head">
                            <span>Windows</span>
                            <button type="button" @click="copy('windows', windowsCommand)">{{ copied === 'windows' ? 'Copied' : 'Copy' }}</button>
                        </div>
                        <pre><code>{{ windowsCommand }}</code></pre>
                    </div>
                </template>
            </template>

            <ul v-if="step < steps.length - 1 && stepErrors[step].length" class="errors" role="alert">
                <li v-for="error in stepErrors[step]" :key="error">{{ error }}</li>
            </ul>
        </section>

        <aside class="structure" :class="{ open: structureOpen }" aria-label="Project structure">
            <button type="button" class="structure-toggle" :aria-expanded="structureOpen" aria-controls="setup-structure-tree" @click="structureOpen = !structureOpen">
                <svg class="chevron" :class="{ open: structureOpen }" viewBox="0 0 24 24" aria-hidden="true"><path d="m9 18 6-6-6-6" /></svg>
                <span class="structure-toggle-label">Project structure</span>
                <span class="badge">{{ createdFiles.length }} files</span>
            </button>
            <div class="structure-head">
                <span class="structure-name" :title="form.name">{{ form.name }}</span>
                <span class="badge">{{ createdFiles.length }} files</span>
                <span class="delta" aria-live="polite"><span v-if="deltaText" class="badge badge-delta">{{ deltaText }}</span></span>
                <button type="button" class="structure-copy" @click="copy('tree', treeCopyText)">
                    <svg v-if="copied === 'tree'" viewBox="0 0 24 24" aria-hidden="true"><path d="M20 6 9 17l-5-5" /></svg>
                    <svg v-else viewBox="0 0 24 24" aria-hidden="true"><rect x="8" y="8" width="14" height="14" rx="2" /><path d="M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2" /></svg>
                    <span>{{ copied === 'tree' ? 'Copied' : 'Copy tree' }}</span>
                </button>
            </div>
            <ul id="setup-structure-tree" class="structure-tree">
                <li v-for="row in treeRows" :key="row.path" class="row" :class="{ fresh: isFresh(row) }">
                    <span v-for="level in row.depth" :key="level" class="guide" :style="{ left: `${level * 14 + 1}px` }" aria-hidden="true"></span>
                    <button
                        v-if="row.expandable"
                        type="button"
                        class="entry folder"
                        :style="{ paddingLeft: `${row.depth * 14 + 8}px` }"
                        :title="rowTitle(row)"
                        :aria-expanded="!isCollapsed(row.path)"
                        @click="toggleFolder(row.path)"
                    >
                        <svg class="chevron" :class="{ open: !isCollapsed(row.path) }" viewBox="0 0 24 24" aria-hidden="true"><path d="m9 18 6-6-6-6" /></svg>
                        <svg v-if="isCollapsed(row.path)" class="icon" viewBox="0 0 24 24" aria-hidden="true">
                            <path d="M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z" />
                        </svg>
                        <svg v-else class="icon" viewBox="0 0 24 24" aria-hidden="true">
                            <path d="m6 14 1.5-2.9A2 2 0 0 1 9.24 10H20a2 2 0 0 1 1.94 2.5l-1.54 6a2 2 0 0 1-1.95 1.5H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H18a2 2 0 0 1 2 2v2" />
                        </svg>
                        <span class="label">{{ row.name }}/</span>
                    </button>
                    <span v-else class="entry" :class="[row.folder ? 'folder' : 'file', { hinted: hintOf(row) }]" :style="{ paddingLeft: `${row.depth * 14 + 8}px` }" :title="rowTitle(row)">
                        <span class="chevron-space" aria-hidden="true"></span>
                        <svg v-if="row.folder" class="icon" viewBox="0 0 24 24" aria-hidden="true">
                            <path d="M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z" />
                        </svg>
                        <svg v-else class="icon" viewBox="0 0 24 24" aria-hidden="true">
                            <path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z" />
                            <path d="M14 2v4a2 2 0 0 0 2 2h4" />
                        </svg>
                        <span class="label">{{ row.name }}{{ row.folder ? '/' : '' }}</span>
                        <span v-if="hintOf(row)" class="hint-dot" aria-hidden="true"></span>
                        <span v-if="hintOf(row)" class="visually-hidden">, {{ hintOf(row) }}</span>
                    </span>
                </li>
            </ul>
        </aside>

        <div class="nav">
            <button type="button" class="secondary" :disabled="step === 0" @click="go(step - 1)">Back</button>
            <button v-if="step < steps.length - 2" type="button" class="link" @click="go(steps.length - 1)">Skip to the command</button>
            <button v-if="step < steps.length - 1" type="button" class="primary" :disabled="stepErrors[step].length > 0" @click="go(step + 1)">
                {{ step === steps.length - 2 ? 'Show the command' : 'Next' }}
            </button>
            <button v-else type="button" class="link" @click="go(0)">Back to the start</button>
        </div>
    </div>
</template>

<style scoped>
.setup-wizard {
    margin: 24px 0;
    border: 1px solid var(--vp-c-divider);
    border-radius: 12px;
    background: var(--vp-c-bg-soft);
    overflow: clip;
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(270px, 320px);
    grid-template-rows: auto 1fr auto;
    grid-template-areas:
        'stepper stepper'
        'panel structure'
        'nav nav';
}

.structure {
    grid-area: structure;
    align-self: start;
    position: sticky;
    top: calc(var(--vp-nav-height, 64px) + 16px);
    max-height: calc(100vh - var(--vp-nav-height, 64px) - 32px);
    overflow-y: auto;
    overflow-x: hidden;
    border-left: 1px solid var(--vp-c-divider);
    background: var(--vp-c-bg);
}

.structure svg {
    flex: none;
    fill: none;
    stroke: currentColor;
    stroke-width: 2;
    stroke-linecap: round;
    stroke-linejoin: round;
}

.structure-head {
    position: sticky;
    top: 0;
    z-index: 1;
    display: flex;
    align-items: center;
    gap: 6px;
    min-height: 44px;
    padding: 8px 10px 8px 14px;
    border-bottom: 1px solid var(--vp-c-divider);
    background: var(--vp-c-bg);
    font-size: 13px;
}

.structure-name {
    min-width: 0;
    overflow: hidden;
    color: var(--vp-c-text-1);
    font-weight: 500;
    text-overflow: ellipsis;
    white-space: nowrap;
}

.badge {
    flex: none;
    padding: 1px 7px;
    border: 1px solid var(--vp-c-divider);
    border-radius: 999px;
    color: var(--vp-c-text-2);
    font-size: 11px;
    font-variant-numeric: tabular-nums;
    line-height: 16px;
    white-space: nowrap;
}

.delta {
    display: contents;
}

.badge-delta {
    border-color: transparent;
    background: var(--vp-c-brand-soft);
    color: var(--vp-c-brand-1);
}

.structure-copy {
    display: inline-flex;
    flex: none;
    align-items: center;
    gap: 5px;
    margin-left: auto;
    padding: 3px 8px;
    border: 1px solid var(--vp-c-divider);
    border-radius: 6px;
    background: transparent;
    color: var(--vp-c-text-2);
    font-size: 12px;
    font-weight: 500;
    line-height: 18px;
    cursor: pointer;
    transition: background-color 0.15s, color 0.15s;
}

.structure-copy:hover {
    background: var(--vp-c-default-soft);
    color: var(--vp-c-text-1);
}

.structure-copy svg {
    width: 13px;
    height: 13px;
}

.visually-hidden {
    position: absolute;
    width: 1px;
    height: 1px;
    margin: -1px;
    padding: 0;
    overflow: hidden;
    clip: rect(0, 0, 0, 0);
    white-space: nowrap;
    border: 0;
}

.structure-toggle {
    display: none;
    align-items: center;
    gap: 8px;
    width: 100%;
    padding: 12px 14px;
    border: 0;
    background: transparent;
    color: var(--vp-c-text-1);
    font-size: 14px;
    font-weight: 500;
    text-align: left;
    cursor: pointer;
}

.structure-toggle .chevron {
    color: var(--vp-c-text-2);
}

.structure-toggle-label {
    flex: 1;
}

.structure-tree {
    margin: 0;
    padding: 6px 6px 12px;
    list-style: none;
    font-family: var(--vp-font-family-mono);
    font-size: 12.5px;
}

.row {
    position: relative;
    margin: 0;
    border-radius: 6px;
}

.row:hover {
    background: var(--vp-c-default-soft);
}

.row.fresh {
    animation: structure-fresh 1.6s ease-out;
}

@keyframes structure-fresh {
    from {
        background: var(--vp-c-brand-soft);
    }
    to {
        background: transparent;
    }
}

.guide {
    position: absolute;
    top: 0;
    bottom: 0;
    width: 1px;
    background: var(--vp-c-divider);
    pointer-events: none;
}

.entry {
    display: flex;
    align-items: center;
    gap: 4px;
    width: 100%;
    min-width: 0;
    height: 26px;
    padding-right: 8px;
    border: 0;
    border-radius: 6px;
    background: transparent;
    color: var(--vp-c-text-2);
    font: inherit;
    text-align: left;
}

button.entry {
    cursor: pointer;
}

button.entry:focus-visible {
    outline: 2px solid var(--vp-c-brand-1);
    outline-offset: -2px;
}

.entry.folder {
    color: var(--vp-c-text-1);
    font-weight: 500;
}

.entry.hinted {
    color: var(--vp-c-text-1);
}

.label {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
}

.chevron,
.chevron-space {
    flex: none;
    width: 14px;
    height: 14px;
}

.chevron {
    color: var(--vp-c-text-3);
    transition: transform 0.15s;
}

.chevron.open {
    transform: rotate(90deg);
}

.icon {
    width: 14px;
    height: 14px;
    margin-right: 2px;
    color: var(--vp-c-text-3);
}

.entry.folder .icon {
    color: var(--vp-c-text-2);
}

.hint-dot {
    flex: none;
    width: 5px;
    height: 5px;
    margin-left: 2px;
    border-radius: 50%;
    background: var(--vp-c-brand-1);
    opacity: 0.55;
}

@media (prefers-reduced-motion: reduce) {
    .row.fresh {
        animation: none;
        background: var(--vp-c-brand-soft);
    }

    .chevron {
        transition: none;
    }
}

@media (max-width: 1099px) {
    .setup-wizard {
        grid-template-columns: minmax(0, 1fr);
        grid-template-rows: auto auto auto auto;
        grid-template-areas:
            'stepper'
            'panel'
            'structure'
            'nav';
    }

    .structure {
        position: static;
        max-height: none;
        overflow: visible;
        border-left: 0;
        border-top: 1px solid var(--vp-c-divider);
    }

    .structure-toggle {
        display: flex;
    }

    .structure-head {
        position: static;
        border-top: 1px solid var(--vp-c-divider);
    }

    .structure-tree {
        max-height: 60vh;
        overflow-y: auto;
    }

    .structure-head .structure-name,
    .structure-head > .badge {
        display: none;
    }

    .structure:not(.open) .structure-head,
    .structure:not(.open) .structure-tree {
        display: none;
    }
}

.stepper {
    grid-area: stepper;
    display: flex;
    gap: 2px;
    margin: 0;
    padding: 10px;
    list-style: none;
    border-bottom: 1px solid var(--vp-c-divider);
    container-type: inline-size;
}

.stepper li {
    flex: 1 1 auto;
    min-width: 0;
    margin: 0;
}

.stepper button {
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 6px;
    width: 100%;
    padding: 6px 8px;
    border: 0;
    border-radius: 8px;
    background: transparent;
    color: var(--vp-c-text-2);
    font-size: 13px;
    font-weight: 500;
    cursor: pointer;
    white-space: nowrap;
}

.stepper .title {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
}

@container (max-width: 680px) {
    .stepper li:has(.active) {
        flex: 0 0 auto;
    }

    .stepper button:not(.active) .title {
        display: none;
    }
}

.stepper button:hover {
    background: var(--vp-c-default-soft);
}

.stepper .number {
    display: inline-grid;
    place-items: center;
    width: 22px;
    height: 22px;
    border: 1px solid var(--vp-c-divider);
    border-radius: 50%;
    background: var(--vp-c-bg);
    font-size: 12px;
}

.stepper .done .number {
    border-color: var(--vp-c-brand-1);
    color: var(--vp-c-brand-1);
}

.stepper .active {
    color: var(--vp-c-text-1);
}

.stepper .active .number {
    border-color: var(--vp-button-brand-border);
    background: var(--vp-button-brand-bg);
    color: var(--vp-button-brand-text);
}

.stepper .invalid .number {
    border-color: var(--vp-c-danger-1);
    color: var(--vp-c-danger-1);
}

.panel {
    grid-area: panel;
    min-width: 0;
    padding: 20px;
}

.panel h3 {
    margin: 0;
    padding: 0;
    border: 0;
    font-size: 18px;
}

.lead {
    margin: 4px 0 16px;
    color: var(--vp-c-text-2);
    font-size: 14px;
}

.fields {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
    gap: 12px;
}

.nested {
    margin-top: 16px;
}

label {
    display: flex;
    flex-direction: column;
    gap: 4px;
    font-size: 14px;
}

label > span {
    color: var(--vp-c-text-2);
}

input:not([type='checkbox']):not([type='radio']),
select {
    padding: 6px 10px;
    border: 1px solid var(--vp-c-divider);
    border-radius: 6px;
    background: var(--vp-c-bg);
    color: var(--vp-c-text-1);
    font-size: 14px;
}

input::placeholder {
    color: var(--vp-c-text-3);
}

input:focus-visible,
select:focus-visible,
button:focus-visible,
.card:focus-within,
.choice:focus-within {
    outline: 2px solid var(--vp-c-brand-1);
    outline-offset: 1px;
}

.cards,
.choices {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
    gap: 10px;
}

.choices {
    grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
}

.card,
.choice {
    position: relative;
    gap: 2px;
    padding: 12px 12px 12px 38px;
    border: 1px solid var(--vp-c-divider);
    border-radius: 10px;
    background: var(--vp-c-bg);
    cursor: pointer;
    transition: border-color 0.15s, background-color 0.15s;
}

.card:hover,
.choice:hover {
    border-color: var(--vp-c-brand-2);
}

.card.on,
.choice.on {
    border-color: var(--vp-c-brand-1);
    background: var(--vp-c-brand-soft);
}

.card.muted {
    cursor: not-allowed;
    opacity: 0.6;
}

.card input,
.choice input {
    position: absolute;
    top: 14px;
    left: 12px;
    margin: 0;
    accent-color: var(--vp-c-brand-1);
}

.card-label {
    color: var(--vp-c-text-1) !important;
    font-weight: 600;
}

.card-hint {
    font-size: 13px;
    line-height: 1.4;
}

.summary {
    margin: 12px 0 0;
    padding-left: 20px;
    font-size: 14px;
}

.summary li {
    margin: 2px 0;
}

.errors {
    margin: 16px 0 0;
    padding-left: 20px;
    color: var(--vp-c-danger-1);
    font-size: 14px;
}

.command {
    margin-top: 16px;
}

.share {
    margin-top: 16px;
    padding-top: 12px;
    border-top: 1px solid var(--vp-c-divider);
}

.command-head {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 12px;
    font-size: 13px;
    color: var(--vp-c-text-2);
}

.command-head button {
    flex-shrink: 0;
    white-space: nowrap;
    padding: 2px 10px;
    border: 1px solid var(--vp-c-divider);
    border-radius: 6px;
    background: var(--vp-c-bg);
    color: var(--vp-c-text-1);
    font-size: 13px;
    cursor: pointer;
}

pre {
    margin: 6px 0 0;
    padding: 12px;
    border-radius: 8px;
    background: var(--vp-code-block-bg);
    overflow-x: auto;
}

pre code {
    font-family: var(--vp-font-family-mono);
    font-size: 13px;
    white-space: pre-wrap;
    word-break: break-all;
    color: var(--vp-c-text-1);
}

.nav {
    grid-area: nav;
    align-self: end;
    display: flex;
    justify-content: flex-end;
    align-items: center;
    gap: 8px;
    padding: 12px 20px;
    border-top: 1px solid var(--vp-c-divider);
}

.nav .secondary {
    margin-right: auto;
}

.nav button {
    padding: 6px 16px;
    border: 1px solid var(--vp-c-divider);
    border-radius: 8px;
    background: var(--vp-c-bg);
    color: var(--vp-c-text-1);
    font-size: 14px;
    font-weight: 500;
    cursor: pointer;
}

.nav button:disabled {
    cursor: not-allowed;
    opacity: 0.5;
}

.nav .primary {
    border-color: var(--vp-button-brand-border);
    background: var(--vp-button-brand-bg);
    color: var(--vp-button-brand-text);
}

.nav .primary:hover:not(:disabled) {
    border-color: var(--vp-button-brand-hover-border);
    background: var(--vp-button-brand-hover-bg);
    color: var(--vp-button-brand-hover-text);
}

.nav .link {
    border: 0;
    background: transparent;
    color: var(--vp-c-brand-1);
}
</style>
