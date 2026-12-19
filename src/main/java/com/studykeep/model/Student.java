package com.studykeep.model;

/** A student: keeps notes, checklists and deadline reminders. */
public class Student extends User {
    public Student(String id, String fullName, String email, AccountStatus status) {
        super(id, fullName, email, status);
    }

    @Override public Role getRole() { return Role.STUDENT; }
    @Override public String getDashboardView() { return "StudentDashboard.fxml"; }
}
