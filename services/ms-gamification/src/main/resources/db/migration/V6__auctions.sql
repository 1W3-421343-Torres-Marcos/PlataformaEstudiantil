CREATE TABLE course_auctions (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL,
    created_by UUID NOT NULL,
    item_type VARCHAR(24) NOT NULL CHECK (item_type IN ('EXTRA_LIFE', 'LIFE_SHIELD')),
    title VARCHAR(160) NOT NULL,
    description TEXT,
    min_bid_coins INT NOT NULL DEFAULT 1 CHECK (min_bid_coins >= 1),
    highest_bid_coins INT NOT NULL DEFAULT 0,
    highest_bidder_user_id UUID,
    status VARCHAR(16) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED', 'CANCELLED')),
    ends_at TIMESTAMPTZ NOT NULL,
    winner_user_id UUID,
    winning_bid_coins INT,
    closed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_course_auctions_course_status
    ON course_auctions (course_id, status, ends_at);

CREATE TABLE course_auction_bids (
    id UUID PRIMARY KEY,
    auction_id UUID NOT NULL REFERENCES course_auctions (id),
    course_id UUID NOT NULL,
    bidder_user_id UUID NOT NULL,
    amount_coins INT NOT NULL CHECK (amount_coins >= 1),
    status VARCHAR(24) NOT NULL CHECK (status IN ('ACTIVE_HOLD', 'OUTBID_RELEASED', 'WON_CAPTURED', 'CANCELLED_RELEASED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_course_auction_bids_auction
    ON course_auction_bids (auction_id, amount_coins DESC);
