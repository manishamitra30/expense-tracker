package com.example.expenses;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "categories")
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 40)
    private String name;

    @Column(nullable = false, length = 7)
    private String color;

    @Column(length = 16)
    private String icon;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Category() {}

    public Category(User user, String name, String color, String icon) {
        this.user = user;
        this.name = name;
        this.color = color;
        this.icon = icon;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public String getName() { return name; }
    public String getColor() { return color; }
    public String getIcon() { return icon; }

    public void setName(String name) { this.name = name; }
    public void setColor(String color) { this.color = color; }
    public void setIcon(String icon) { this.icon = icon; }
}
