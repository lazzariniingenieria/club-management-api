ALTER TABLE reservation DROP CONSTRAINT ck_reservation_status;
ALTER TABLE reservation ADD CONSTRAINT ck_reservation_status CHECK (status IN ('PENDING', 'CONFIRMED', 'REJECTED', 'CANCELLED'));

ALTER TABLE reservation ADD COLUMN reviewed_at TIMESTAMPTZ;
ALTER TABLE reservation ADD COLUMN reviewed_by_user_id BIGINT;
ALTER TABLE reservation ADD CONSTRAINT fk_reservation_reviewed_by FOREIGN KEY (reviewed_by_user_id) REFERENCES user_account(id);
ALTER TABLE reservation ADD CONSTRAINT ck_reservation_review_fields_together CHECK ((reviewed_at IS NULL) = (reviewed_by_user_id IS NULL));
ALTER TABLE reservation ADD CONSTRAINT ck_reservation_pending_not_reviewed CHECK (status <> 'PENDING' OR reviewed_at IS NULL);
ALTER TABLE reservation ADD CONSTRAINT ck_reservation_rejected_is_reviewed CHECK (status <> 'REJECTED' OR reviewed_at IS NOT NULL);

CREATE INDEX idx_reservation_reviewed_by_user_id ON reservation(reviewed_by_user_id);
