import { apiWith, BoardLimits, cookies } from '#api';
import { defineQuery, readQuery } from '#routes';
import type { PageLoad } from './$types';

export const _query = defineQuery({ search: 'string', status: ['TODO', 'DOING', 'DONE'], label: 'string' });

export const load: PageLoad = async (event) => {
    const api = apiWith(event);
    const query = readQuery(event.url, _query);
    const [first, stats] = await Promise.all([
        api.tasks.list({ ...query, limit: BoardLimits.PAGE_SIZE, mine: cookies.boardMine.get() }),
        api.stats.list()
    ]);
    return { first, stats, query };
};

export const _nav = { title: 'nav-board', icon: 'LayoutDashboard', order: 1 };
