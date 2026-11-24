package com.quackshot.ra;

public class Achievement {
    private final int id;
    private final String title;
    private final String description;
    private final int points;
    private final String badgeName;
    private boolean unlocked;

    public Achievement(int id, String title, String description, int points, String badgeName) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.points = points;
        this.badgeName = badgeName;
        this.unlocked = false;
    }

    public int getId() { return id; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public int getPoints() { return points; }
    public String getBadgeName() { return badgeName; }
    public boolean isUnlocked() { return unlocked; }
    public void setUnlocked(boolean unlocked) { this.unlocked = unlocked; }
}
