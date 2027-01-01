-- A construction project's site diary (one entry per day) and its change orders (variations).

CREATE TABLE IF NOT EXISTS construction_daily_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL,
    log_date DATE NOT NULL,
    weather VARCHAR(30),
    workers_on_site INTEGER CHECK (workers_on_site IS NULL OR workers_on_site >= 0),
    work_done TEXT NOT NULL,
    delays TEXT,
    incidents TEXT,
    visitors TEXT,
    notes TEXT,
    author_id UUID,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT fk_daily_log_project FOREIGN KEY (project_id) REFERENCES construction_projects(id) ON DELETE CASCADE,
    CONSTRAINT fk_daily_log_author FOREIGN KEY (author_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT unique_daily_log_project_date UNIQUE (project_id, log_date),
    CONSTRAINT chk_daily_log_weather CHECK (weather IS NULL OR weather IN ('SUNNY', 'CLOUDY', 'RAINY', 'STORMY', 'WINDY', 'HOT', 'COLD'))
);

CREATE INDEX IF NOT EXISTS idx_daily_logs_project_date ON construction_daily_logs(project_id, log_date DESC);

CREATE TABLE IF NOT EXISTS construction_change_orders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL,
    phase_id UUID,
    number INTEGER NOT NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT NOT NULL,
    reason VARCHAR(40),
    cost_impact NUMERIC(19, 2) NOT NULL DEFAULT 0,
    time_impact_days INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'PROPOSED',
    requested_by UUID,
    decided_by UUID,
    decided_at TIMESTAMP,
    decision_note TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT fk_change_order_project FOREIGN KEY (project_id) REFERENCES construction_projects(id) ON DELETE CASCADE,
    CONSTRAINT fk_change_order_phase FOREIGN KEY (phase_id) REFERENCES construction_phases(id) ON DELETE SET NULL,
    CONSTRAINT fk_change_order_requester FOREIGN KEY (requested_by) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT fk_change_order_decider FOREIGN KEY (decided_by) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT unique_change_order_number UNIQUE (project_id, number),
    CONSTRAINT chk_change_order_status CHECK (status IN ('PROPOSED', 'APPROVED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT chk_change_order_reason CHECK (reason IS NULL OR reason IN ('CLIENT_REQUEST', 'DESIGN_CHANGE', 'SITE_CONDITION', 'REGULATION', 'ERROR_OR_OMISSION', 'PRICE_CHANGE', 'OTHER'))
);

CREATE INDEX IF NOT EXISTS idx_change_orders_project ON construction_change_orders(project_id, number);
