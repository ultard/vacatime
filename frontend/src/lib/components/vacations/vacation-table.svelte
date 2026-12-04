<script lang="ts">
	import type { SvelteSet } from 'svelte/reactivity';
	import Flame from '@lucide/svelte/icons/flame';
	import Archive from '@lucide/svelte/icons/archive';
	import ArrowDown from '@lucide/svelte/icons/arrow-down';
	import ArrowUp from '@lucide/svelte/icons/arrow-up';
	import ArrowUpDown from '@lucide/svelte/icons/arrow-up-down';
	import * as Table from '#lib/components/ui/table/index.js';
	import { Checkbox } from '#lib/components/ui/checkbox/index.js';
	import StatusBadge from '#lib/components/app/status-badge.svelte';
	import PriorityBadge from '#lib/components/app/priority-badge.svelte';
	import UserAvatar from '#lib/components/app/user-avatar.svelte';
	import type { VacationDto, VacationSort } from '#lib/api/types.ts';
	import { m } from '#lib/paraglide/messages.js';
	import { formatRange } from '#lib/utils/date.ts';

	let {
		vacations,
		selected,
		selectable,
		sort,
		direction,
		onopen,
		onsort
	}: {
		vacations: VacationDto[];
		selected: SvelteSet<string>;
		selectable: boolean;
		sort: VacationSort;
		direction: 'ASC' | 'DESC';
		onopen: (vacation: VacationDto, event: MouseEvent) => void;
		onsort: (sort: VacationSort, direction: 'ASC' | 'DESC') => void;
	} = $props();

	const allSelected = $derived(vacations.length > 0 && vacations.every((v) => selected.has(v.id)));
	const someSelected = $derived(!allSelected && vacations.some((v) => selected.has(v.id)));

	/** Direction a column sorts in on its first click: dates and counts newest or largest first, text A to Z. */
	const FIRST_DIRECTION: Record<VacationSort, 'ASC' | 'DESC'> = {
		createdAt: 'DESC',
		startDate: 'DESC',
		daysCount: 'DESC',
		title: 'ASC',
		vacationNumber: 'ASC',
		employee: 'ASC',
		vacationType: 'ASC',
		status: 'ASC',
		priority: 'ASC'
	};

	function sortBy(field: VacationSort) {
		if (field !== sort) onsort(field, FIRST_DIRECTION[field]);
		else onsort(field, direction === 'ASC' ? 'DESC' : 'ASC');
	}

	function sortIcon(field: VacationSort) {
		if (field !== sort) return ArrowUpDown;
		return direction === 'ASC' ? ArrowUp : ArrowDown;
	}

	function ariaSort(field: VacationSort) {
		if (field !== sort) return 'none';
		return direction === 'ASC' ? 'ascending' : 'descending';
	}

	function toggleAll(checked: boolean) {
		for (const v of vacations) {
			if (checked) selected.add(v.id);
			else selected.delete(v.id);
		}
	}
</script>

{#snippet sortHead(field: VacationSort, label: string, className?: string)}
	{@const Icon = sortIcon(field)}
	<Table.Head class={className} aria-sort={ariaSort(field)}>
		<button
			type="button"
			class="hover:text-primary inline-flex items-center gap-1"
			onclick={() => sortBy(field)}
		>
			{label}
			<Icon class="size-3.5 opacity-60" aria-hidden="true" />
		</button>
	</Table.Head>
{/snippet}

<div class="@container overflow-hidden rounded-xl border">
	<Table.Root>
		<Table.Header class="bg-muted/40">
			<Table.Row>
				{#if selectable}
					<Table.Head class="w-10">
						<Checkbox
							checked={allSelected}
							indeterminate={someSelected}
							onCheckedChange={(v) => toggleAll(!!v)}
							aria-label={m.select_all()}
						/>
					</Table.Head>
				{/if}
				{@render sortHead('title', m.vac_col_vacation())}
				{@render sortHead('employee', m.vac_col_employee(), 'hidden @2xl:table-cell')}
				{@render sortHead('vacationType', m.vac_col_type(), 'hidden @4xl:table-cell')}
				{@render sortHead('startDate', m.vac_col_dates())}
				{@render sortHead('status', m.vac_col_status())}
				{@render sortHead('priority', m.vac_col_priority(), 'hidden @3xl:table-cell')}
				<Table.Head class="hidden @5xl:table-cell">{m.vac_col_tags()}</Table.Head>
			</Table.Row>
		</Table.Header>
		<Table.Body>
			{#each vacations as vacation (vacation.id)}
				<Table.Row
					class="cursor-pointer"
					data-state={selected.has(vacation.id) ? 'selected' : undefined}
					onclick={(event: MouseEvent) => {
						if ((event.target as HTMLElement).closest('button, a, input, [role=checkbox]')) return;
						onopen(vacation, event);
					}}
				>
					{#if selectable}
						<Table.Cell>
							<Checkbox
								checked={selected.has(vacation.id)}
								onCheckedChange={(v) => (v ? selected.add(vacation.id) : selected.delete(vacation.id))}
								aria-label={m.select_row({ title: vacation.title })}
							/>
						</Table.Cell>
					{/if}
					<Table.Cell class="max-w-72">
						<a
							href="/vacations/{vacation.id}"
							class="hover:text-primary flex items-center gap-1.5 font-medium"
							onclick={(event) => {
								if (event.metaKey || event.ctrlKey || event.shiftKey || event.button !== 0) return;
								event.preventDefault();
								onopen(vacation, event);
							}}
						>
							{#if vacation.urgent}<Flame class="text-sunset size-3.5 shrink-0" aria-label={m.urgent()} />{/if}
							{#if vacation.archived}<Archive class="text-muted-foreground size-3.5 shrink-0" aria-label={m.archived()} />{/if}
							<span class="truncate">{vacation.title}</span>
						</a>
						<span class="text-muted-foreground block truncate font-mono text-[11px]">{vacation.vacationNumber}</span>
						<span class="text-muted-foreground block truncate text-xs @2xl:hidden">{vacation.employee.fullName}</span>
					</Table.Cell>
					<Table.Cell class="hidden @2xl:table-cell">
						<span class="flex items-center gap-2">
							<UserAvatar name={vacation.employee.fullName} class="size-7" />
							<span class="truncate">{vacation.employee.fullName}</span>
						</span>
					</Table.Cell>
					<Table.Cell class="text-muted-foreground hidden @4xl:table-cell">{vacation.vacationType.name}</Table.Cell>
					<Table.Cell class="whitespace-nowrap">
						<span class="tabular-nums">{formatRange(vacation.startDate, vacation.endDate)}</span>
						<span class="text-muted-foreground block text-xs tabular-nums">{m.days_count({ count: vacation.daysCount })}</span>
					</Table.Cell>
					<Table.Cell><StatusBadge status={vacation.status} /></Table.Cell>
					<Table.Cell class="hidden @3xl:table-cell"><PriorityBadge priority={vacation.priority} /></Table.Cell>
					<Table.Cell class="hidden max-w-48 @5xl:table-cell">
						<span class="flex flex-wrap gap-1">
							{#each vacation.tags as tag (tag)}
								<span class="bg-secondary rounded px-1.5 py-0.5 text-[11px]">{tag}</span>
							{/each}
						</span>
					</Table.Cell>
				</Table.Row>
			{/each}
		</Table.Body>
	</Table.Root>
</div>
