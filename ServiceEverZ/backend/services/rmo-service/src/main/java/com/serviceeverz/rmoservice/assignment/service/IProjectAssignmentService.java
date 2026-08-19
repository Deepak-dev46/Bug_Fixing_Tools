package com.serviceeverz.rmoservice.assignment.service;
 
import com.serviceeverz.rmoservice.assignment.dto.*;
import java.util.List;
 
public interface IProjectAssignmentService {
 
    List<ProjectMemberResponse> assignMembers(Long projectId, AssignMembersRequest req, String assignedBy);
 
    List<ProjectMemberResponse> getMembersForProject(Long projectId);
 
    List<ProjectMemberResponse> getProjectsForUser(String userId);
 
    ProjectMemberResponse updateAssignment(Long projectId, String userId, UpdateAssignmentRequest req);
 
    void removeMember(Long projectId, String userId);
}