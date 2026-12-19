package com.studykeep.model;

/** Builds the right User subclass from a role (Factory pattern). Add a case here for each new role. */
public final class UserFactory {
    private UserFactory() {}

    public static User create(Role role, String id, String fullName, String email, AccountStatus status) {
        return switch (role == null ? Role.STUDENT : role) {
            case STUDENT -> new Student(id, fullName, email, status);
        };
    }

    /** Same, from the text stored in the database ("STUDENT"). Unknown roles are treated as STUDENT. */
    public static User create(String role, String id, String fullName, String email, String status) {
        Role r;
        AccountStatus s;
        try { r = Role.valueOf(role); } catch (RuntimeException e) { r = Role.STUDENT; }
        try { s = AccountStatus.valueOf(status); } catch (RuntimeException e) { s = AccountStatus.ACTIVE; }
        return create(r, id, fullName, email, s);
    }
}
