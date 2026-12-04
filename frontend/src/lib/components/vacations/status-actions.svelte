<script lang="ts">
	import { toast } from 'svelte-sonner';
	import ChevronDown from '@lucide/svelte/icons/chevron-down';
	import Check from '@lucide/svelte/icons/check';
	import Send from '@lucide/svelte/icons/send';
	import Ban from '@lucide/svelte/icons/ban';
	import { Button } from '#lib/components/ui/button/index.js';
	import * as DropdownMenu from '#lib/components/ui/dropdown-menu/index.js';
	import ConfirmDialog from '#lib/components/app/confirm-dialog.svelte';
	import {
		VACATION_STATUSES,
		type StaffingShortageDto,
		type VacationDto,
		type VacationStatus
	} from '#lib/api/types.ts';
	import { changeStatus, getStaffingImpact, getVacation } from '#lib/remote/vacations.remote.ts';
	import { statusLabel } from '#lib/labels.ts';
	import { m } from '#lib/paraglide/messages.js';
	import { formatDate } from '#lib/utils/date.ts';
	import { errorInfo } from '#lib/utils/errors.ts';
	import { canApprove } from '#lib/utils/vacation.ts';

	let { vacation }: { vacation: VacationDto } = $props();

	let shortages = $state<StaffingShortageDto[]>([]);
	let isShortageDialogOpen = $state(false);
	let isCheckingImpact = $state(false);

	const shortageDescription = $derived(
		m.vd_shortage_description({ shifts: shortages.map(describeShortage).join('; ') })
	);

	function describeShortage(shortage: StaffingShortageDto): string {
		return m.vd_shortage_shift({
			date: formatDate(shortage.date),
			department: shortage.departmentName,
			shift: shortage.shiftName,
			available: shortage.availableAfter,
			minimum: shortage.minimumStaff
		});
	}

	/** Approval first checks planned shifts; the server reports shortages but does not block approval. */
	async function handleSelect(status: VacationStatus) {
		if (status !== 'APPROVED') return set(status);

		isCheckingImpact = true;

		try {
			shortages = await getStaffingImpact(vacation.id);
		} catch (error) {
			toast.error(errorInfo(error).message);
			return;
		} finally {
			isCheckingImpact = false;
		}

		if (shortages.length === 0) return set(status);

		isShortageDialogOpen = true;
	}

	function handleApproveAnyway() {
		return set('APPROVED');
	}

	async function set(status: VacationStatus) {
		try {
			await changeStatus({ id: vacation.id, status, version: vacation.version }).updates(
				getVacation(vacation.id).withOverride((v) => ({ ...v, status }))
			);
			toast.success(m.vd_status_changed({ status: statusLabel(status) }));
		} catch (error) {
			const info = errorInfo(error);
			toast.error(info.code === 'VERSION_CONFLICT' ? m.vd_stale() : info.message);
			void getVacation(vacation.id).refresh();
		}
	}

	const quick = $derived.by(() => {
		const actions: { status: VacationStatus; label: string; icon: typeof Check; variant: 'default' | 'outline' }[] = [];
		if (vacation.status === 'DRAFT') actions.push({ status: 'PENDING', label: m.vd_submit(), icon: Send, variant: 'default' });
		if (vacation.status === 'PENDING' && canApprove(vacation)) {
			actions.push({ status: 'APPROVED', label: m.vd_approve(), icon: Check, variant: 'default' });
			actions.push({ status: 'REJECTED', label: m.vd_reject(), icon: Ban, variant: 'outline' });
		}
		return actions;
	});
	const busy = $derived(changeStatus.pending > 0 || isCheckingImpact);
</script>

<div class="flex flex-wrap gap-2">
	{#each quick as action (action.status)}
		<Button size="sm" variant={action.variant} disabled={busy} onclick={() => handleSelect(action.status)}>
			<action.icon />
			{action.label}
		</Button>
	{/each}
	<DropdownMenu.Root>
		<DropdownMenu.Trigger>
			{#snippet child({ props })}
				<Button {...props} size="sm" variant="outline" disabled={busy}>
					{m.vd_change_status()}
					<ChevronDown />
				</Button>
			{/snippet}
		</DropdownMenu.Trigger>
		<DropdownMenu.Content align="start">
			{#each VACATION_STATUSES as status (status)}
				<DropdownMenu.Item
					disabled={status === vacation.status || (status === 'APPROVED' && !canApprove(vacation))}
					onSelect={() => handleSelect(status)}
				>
					<span class="size-2 rounded-full" style:background="var(--status-{status.toLowerCase()})"></span>
					{statusLabel(status)}
				</DropdownMenu.Item>
			{/each}
		</DropdownMenu.Content>
	</DropdownMenu.Root>
</div>

<ConfirmDialog
	bind:open={isShortageDialogOpen}
	title={m.vd_shortage_title()}
	description={shortageDescription}
	confirmLabel={m.vd_approve_anyway()}
	onconfirm={handleApproveAnyway}
/>
