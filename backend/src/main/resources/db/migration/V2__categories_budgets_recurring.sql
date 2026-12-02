-- Custom categories (replaces the fixed enum column), income, budgets,
-- recurring entries and refresh tokens.

CREATE TABLE categories (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name       VARCHAR(40) NOT NULL,
    color      VARCHAR(7)  NOT NULL,
    icon       VARCHAR(16),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_categories_user_name ON categories (user_id, lower(name));

-- Give every existing user the default categories.
INSERT INTO categories (user_id, name, color, icon)
SELECT u.id, d.name, d.color, d.icon
FROM users u
CROSS JOIN (VALUES
    ('Food',          '#D55E00', '🍜'),
    ('Transport',     '#0072B2', '🚌'),
    ('Housing',       '#009E73', '🏠'),
    ('Utilities',     '#A6761D', '💡'),
    ('Entertainment', '#CC79A7', '🎬'),
    ('Health',        '#7B3FA0', '🩺'),
    ('Shopping',      '#5B7083', '🛒'),
    ('Other',         '#8A94A0', '📦'),
    ('Income',        '#1B7F5C', '💰')
) AS d (name, color, icon);

-- Point existing expenses at their category row (old values were FOOD, TRANSPORT, ...).
ALTER TABLE expenses ADD COLUMN category_id BIGINT REFERENCES categories (id);
UPDATE expenses e
SET category_id = c.id
FROM categories c
WHERE c.user_id = e.user_id AND upper(c.name) = e.category;
ALTER TABLE expenses ALTER COLUMN category_id SET NOT NULL;
ALTER TABLE expenses DROP COLUMN category;   -- also drops the old (user_id, category) index
CREATE INDEX idx_expenses_user_category ON expenses (user_id, category_id);

-- Income support.
ALTER TABLE expenses ADD COLUMN entry_type VARCHAR(16) NOT NULL DEFAULT 'EXPENSE'
    CHECK (entry_type IN ('EXPENSE', 'INCOME'));

-- One monthly limit per category.
CREATE TABLE budgets (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    category_id   BIGINT         NOT NULL REFERENCES categories (id) ON DELETE CASCADE,
    monthly_limit NUMERIC(12, 2) NOT NULL CHECK (monthly_limit > 0),
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    UNIQUE (user_id, category_id)
);

-- Recurring rules; the scheduler turns due rules into real expense rows.
CREATE TABLE recurring_expenses (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    description VARCHAR(255)   NOT NULL,
    amount      NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    entry_type  VARCHAR(16)    NOT NULL CHECK (entry_type IN ('EXPENSE', 'INCOME')),
    category_id BIGINT         NOT NULL REFERENCES categories (id),
    frequency   VARCHAR(16)    NOT NULL CHECK (frequency IN ('WEEKLY', 'MONTHLY', 'YEARLY')),
    start_date  DATE           NOT NULL,
    end_date    DATE,
    next_due    DATE           NOT NULL,
    occurrences INT            NOT NULL DEFAULT 0,
    active      BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX idx_recurring_due ON recurring_expenses (active, next_due);

ALTER TABLE expenses ADD COLUMN recurring_id BIGINT REFERENCES recurring_expenses (id) ON DELETE SET NULL;
-- Makes generation idempotent: a rule can never create two rows for the same day.
CREATE UNIQUE INDEX uq_expense_recurring_date ON expenses (recurring_id, expense_date)
    WHERE recurring_id IS NOT NULL;

-- Refresh tokens are stored hashed, never in plain text.
CREATE TABLE refresh_tokens (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked    BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_refresh_tokens_user ON refresh_tokens (user_id);
