-- The audit log outlives the event it is about: without the foreign key, deleting an event no
-- longer deletes its entries, and event_id keeps the id of an event that is gone.
ALTER TABLE audit_log_entry DROP CONSTRAINT audit_log_entry_event_id_fkey;

-- Deletions were stored without their event because of that cascade.
UPDATE audit_log_entry SET event_id = entity_id WHERE action = 'EVENT_DELETED' AND event_id IS NULL;
