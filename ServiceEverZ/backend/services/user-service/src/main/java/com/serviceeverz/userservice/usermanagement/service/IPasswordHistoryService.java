package com.serviceeverz.userservice.usermanagement.service;
 
public interface IPasswordHistoryService {
 
    void savePassword(String userId, String passwordHash);
 
    void validatePasswordReuse(String userId, String rawPassword, String currentPasswordHash);
}
  