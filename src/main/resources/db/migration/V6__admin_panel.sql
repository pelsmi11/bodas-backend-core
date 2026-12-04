-- Flyway V6: team-wide admin panel (per-event device blocks, audit log, anonymous participants).

CREATE TABLE event_device_blocks (
    id         BIGSERIAL PRIMARY KEY,
    event_id   INTEGER                  NOT NULL REFERENCES events(id) ON DELETE CASCADE,
    guest_uuid UUID                     NOT NULL REFERENCES user_devices(guest_uuid) ON DELETE CASCADE,
    blocked_by VARCHAR(255)             NOT NULL,
    blocked_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_event_device_block UNIQUE (event_id, guest_uuid)
);

-- No foreign keys: an audit entry must outlive whatever it describes.
CREATE TABLE admin_audit_log (
    id         BIGSERIAL PRIMARY KEY,
    admin_sub  VARCHAR(255)             NOT NULL,
    action     VARCHAR(40)              NOT NULL,
    event_id   INTEGER,
    target     VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_admin_audit_log_created_at ON admin_audit_log(created_at DESC);

-- Guests who uploaded without signing in were never registered as participants.
INSERT INTO event_participants (event_id, user_id, joined_at, last_accessed_at)
SELECT event_id, user_id,
       COALESCE(MIN(uploaded_at), CURRENT_TIMESTAMP),
       COALESCE(MAX(uploaded_at), CURRENT_TIMESTAMP)
FROM photos
GROUP BY event_id, user_id
ON CONFLICT (event_id, user_id) DO NOTHING;

-- Former global blocks become a block in every event the device's user takes part in.
-- user_devices.blocked/blocked_at are kept (unused) so a running previous version keeps working.
INSERT INTO event_device_blocks (event_id, guest_uuid, blocked_by, blocked_at)
SELECT ep.event_id, d.guest_uuid, 'migration-v6', COALESCE(d.blocked_at, CURRENT_TIMESTAMP)
FROM user_devices d
JOIN event_participants ep ON ep.user_id = d.user_id
WHERE d.blocked;
