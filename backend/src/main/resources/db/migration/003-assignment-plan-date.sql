-- shift_plan_assignments.work_date copies shift_plans.work_date so that UNIQUE (work_date, employee_id)
-- can forbid two shifts for one employee on one date. Until now nothing kept the copy equal to the plan:
-- a row written outside ShiftPlanService could carry another date and slip past that UNIQUE check.
-- The composite foreign key makes the database reject such a row.

ALTER TABLE shift_plans
    ADD CONSTRAINT uq_shift_plans_id_work_date UNIQUE (id, work_date);

ALTER TABLE shift_plan_assignments
    ADD CONSTRAINT fk_assignment_plan_date
        FOREIGN KEY (plan_id, work_date) REFERENCES shift_plans (id, work_date)
            ON DELETE CASCADE ON UPDATE CASCADE;
