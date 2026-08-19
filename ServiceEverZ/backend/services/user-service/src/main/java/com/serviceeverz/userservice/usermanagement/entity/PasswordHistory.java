package com.serviceeverz.userservice.usermanagement.entity;
 
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
 
import java.time.LocalDateTime;
 
@Entity
@Table(name = "password_history")
public class PasswordHistory {
 
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
 
    @Column(nullable = false)
    private String userId;
 
    @Column(nullable = false)
    private String passwordHash;
 
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;
 
    public PasswordHistory() {
    }
 
    public PasswordHistory(String userId, String passwordHash) {
        this.userId = userId;
        this.passwordHash = passwordHash;
    }
 
   
    public void setUserId(String userId) {
		this.userId = userId;
	}

	public void setPasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}

	public void setCreatedAt(LocalDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getUserId() {
        return userId;
    }
 
    public String getPasswordHash() {
        return passwordHash;
    }
 
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
 