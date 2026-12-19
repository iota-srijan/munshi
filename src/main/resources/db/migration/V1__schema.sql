-- Money is always whole paise and quantity is always a whole base unit (gram, millilitre or piece),
-- so there is no rounding anywhere.

CREATE TABLE product (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sku         text    NOT NULL UNIQUE,
    name        text    NOT NULL,
    category    text    NOT NULL,
    unit        text    NOT NULL CHECK (unit IN ('GRAM', 'ML', 'PIECE')),
    loose       boolean NOT NULL,
    pack_size   int     NOT NULL CHECK (pack_size > 0),
    price_paise bigint  NOT NULL CHECK (price_paise > 0),
    in_stock    boolean NOT NULL DEFAULT true
);
COMMENT ON COLUMN product.pack_size   IS 'How many base units the price is for: 1000 for "Rs 44 per kg", 500 for a 500 ml packet';
COMMENT ON COLUMN product.loose       IS 'true = any weight can be sold, false = whole packets only';

-- The words people really use. One word can mean several products ("doodh"), and that is the interesting part.
CREATE TABLE product_word (
    word       text   NOT NULL,
    product_id bigint NOT NULL REFERENCES product,
    learned    boolean NOT NULL DEFAULT false,
    PRIMARY KEY (word, product_id)
);

CREATE TABLE customer (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    channel    text NOT NULL,
    address    text NOT NULL,
    name       text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (channel, address)
);

-- Every message is saved before anything else happens to it. The unique key makes a repeated delivery harmless.
CREATE TABLE message (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id bigint NOT NULL REFERENCES customer,
    external_id text   NOT NULL,
    body        text   NOT NULL,
    status      text   NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'DONE', 'NEEDS_PERSON', 'HANDLED')),
    attempts    int    NOT NULL DEFAULT 0,
    reason      text,
    received_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (customer_id, external_id)
);
CREATE INDEX message_waiting ON message (id) WHERE status = 'NEW';
CREATE INDEX message_by_customer ON message (customer_id, id);

-- Replies wait here until the channel has really sent them.
CREATE TABLE reply (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id bigint NOT NULL REFERENCES customer,
    message_id  bigint REFERENCES message,
    body        text   NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    sent_at     timestamptz
);
CREATE INDEX reply_unsent ON reply (id) WHERE sent_at IS NULL;
CREATE INDEX reply_by_customer ON reply (customer_id, id);

CREATE TABLE shop_order (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id  bigint NOT NULL REFERENCES customer,
    status       text   NOT NULL CHECK (status IN ('OPEN', 'CONFIRMED', 'REJECTED', 'CANCELLED')),
    total_paise  bigint NOT NULL DEFAULT 0,
    version      int    NOT NULL DEFAULT 0,
    pay_by       text   CHECK (pay_by IN ('CASH', 'KHATA')),
    created_at   timestamptz NOT NULL DEFAULT now(),
    decided_at   timestamptz,
    CHECK (status <> 'CONFIRMED' OR pay_by IS NOT NULL)
);
-- A customer has at most one order being put together. The database enforces it, not only the code.
CREATE UNIQUE INDEX one_open_order ON shop_order (customer_id) WHERE status = 'OPEN';

CREATE TABLE order_line (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id    bigint NOT NULL REFERENCES shop_order,
    said        text   NOT NULL,
    said_amount text   NOT NULL DEFAULT '',
    state       text   NOT NULL CHECK (state IN ('OK', 'WHICH', 'HOW_MUCH', 'NOT_SOLD')),
    product_id  bigint REFERENCES product,
    quantity    int    CHECK (quantity > 0),
    price_paise bigint NOT NULL DEFAULT 0,
    options     bigint[] NOT NULL DEFAULT '{}',
    warning     text,
    CHECK (state <> 'OK' OR (product_id IS NOT NULL AND quantity IS NOT NULL))
);
CREATE INDEX order_line_by_order ON order_line (order_id);

-- The khata: a list of entries that are only ever added. The balance is their sum.
CREATE TABLE khata_entry (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id  bigint NOT NULL REFERENCES customer,
    order_id     bigint UNIQUE REFERENCES shop_order,
    amount_paise bigint NOT NULL CHECK (amount_paise <> 0),
    note         text   NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now()
);
COMMENT ON COLUMN khata_entry.amount_paise IS 'Positive = the customer owes more, negative = the customer paid';
CREATE INDEX khata_by_customer ON khata_entry (customer_id);

-- What the shopkeeper changed. These are the mistakes worth learning from, and future eval cases.
CREATE TABLE correction (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id        bigint NOT NULL REFERENCES shop_order,
    said            text   NOT NULL,
    said_amount     text   NOT NULL,
    from_product_id bigint REFERENCES product,
    to_product_id   bigint REFERENCES product,
    from_quantity   int,
    to_quantity     int,
    created_at      timestamptz NOT NULL DEFAULT now()
);

-- One row per call to a model: what it cost, how long it took and what it answered.
CREATE TABLE ai_call (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    task          text   NOT NULL,
    model         text,
    prompt_tokens int,
    answer_tokens int,
    millis        bigint NOT NULL,
    ok            boolean NOT NULL,
    answer        text,
    created_at    timestamptz NOT NULL DEFAULT now()
);
