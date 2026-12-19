package com.studykeep.model;

/**
 * Shared base for everything that syncs between computers (notes and categories): identity,
 * last-save-wins time, delete marker (tombstone), server sequence number and owner.
 */
public abstract class SyncedRecord {
    private String id;
    private long updatedAt;        // used for last-save-wins
    private boolean deleted;       // deleted records are kept as tombstones so deletions sync
    private long seq;              // set by the database only
    private String ownerId;        // set by the database only

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
    public boolean isDeleted() { return deleted; }
    public void setDeleted(boolean deleted) { this.deleted = deleted; }
    public long getSeq() { return seq; }
    public void setSeq(long seq) { this.seq = seq; }
    public String getOwnerId() { return ownerId; }
    public void setOwnerId(String ownerId) { this.ownerId = ownerId; }

    /** Marks the record as changed now. updatedAt always grows, so "last save wins" is well defined. */
    public void touch() {
        updatedAt = Math.max(System.currentTimeMillis(), updatedAt + 1);
    }

    /** Copies the shared fields into another record of the same kind. Subclasses call this from copy(). */
    protected void copySyncedFieldsTo(SyncedRecord target) {
        target.id = id;
        target.updatedAt = updatedAt;
        target.deleted = deleted;
        target.seq = seq;
        target.ownerId = ownerId;
    }
}
