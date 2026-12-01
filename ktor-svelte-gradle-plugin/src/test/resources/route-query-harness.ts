const { routes, defineQuery, readQuery } = await import(process.argv[2]);

const schema = defineQuery({
    q: 'string',
    page: 'number',
    open: 'boolean',
    tags: 'string[]',
    ids: 'number[]',
    sort: ['new', 'top']
});

const results = {
    plain: routes.search(),
    emptyQuery: routes.search({ query: {} }),
    withQuery: routes.search({ query: { q: 'red shoes & more', page: 2, open: true, tags: ['a', 'b'], skipped: undefined } }),
    withParams: routes.notesId({ id: 4 }, { query: { tab: 'edit' } }),
    withoutQuery: routes.about(),
    read: readQuery(new URL('https://example.com/search?q=red+shoes&page=2&open=false&tags=a&tags=b&ids=1&ids=x&ids=3&sort=top&extra=1'), schema),
    readInvalid: readQuery(new URLSearchParams('q=&page=abc&open=yes&sort=old&ids='), schema)
};

console.log(JSON.stringify(results));
