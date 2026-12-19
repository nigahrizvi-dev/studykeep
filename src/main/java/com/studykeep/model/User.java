package com.studykeep.model;

/** Someone who can sign in. Each role is a subclass (Student is the only one today). */
public abstract class User {
    private final String id;
    private final String fullName;
    private final String email;
    private final AccountStatus status;

    protected User(String id, String fullName, String email, AccountStatus status) {
        this.id = id;
        this.fullName = fullName == null ? "" : fullName;
        this.email = email == null ? "" : email;
        this.status = status == null ? AccountStatus.ACTIVE : status;
    }

    public String getId() { return id; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public AccountStatus getStatus() { return status; }

    /** The name to greet the user with: their name, or their email if they gave none. */
    public String getDisplayName() { return fullName.isBlank() ? email : fullName; }

    public abstract Role getRole();

    /** The FXML screen this user lands on after signing in. */
    public abstract String getDashboardView();
}
