<script lang="ts">
    import { onNavigate, type OnNavigate } from '$app/navigation';

    interface Props {
        skip?: (navigation: OnNavigate) => boolean;
    }

    const samePage = (navigation: OnNavigate) => navigation.from?.url.pathname === navigation.to?.url.pathname;

    let { skip = samePage }: Props = $props();

    onNavigate((navigation) => {
        if (!document.startViewTransition) return;
        if (matchMedia('(prefers-reduced-motion: reduce)').matches || skip(navigation)) return;
        return new Promise((resolve) => {
            document.startViewTransition(async () => {
                resolve();
                await navigation.complete.catch(() => undefined);
            });
        });
    });
</script>
