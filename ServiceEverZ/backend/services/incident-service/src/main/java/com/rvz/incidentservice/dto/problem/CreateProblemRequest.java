package com.rvz.incidentservice.dto.problem;

/**
 * Mirrors problem-service's {@code CreateProblemRequest} wire contract.
 * Kept as a plain local DTO (each microservice owns its own DTOs) so
 * incident-service has no compile-time dependency on problem-service.
 */
public class CreateProblemRequest {

    private String title;
    private String description;
    private String priority;   // ProblemPriority: LOW / MEDIUM / HIGH
    private String impact;     // ProblemImpact: LOW / MEDIUM / HIGH
    private Long categoryId;
    private Long subCategoryId;
    private String ciName;
    private Long createdBySpId;
    private Long triggeringIncidentId;

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }

    public String getImpact() { return impact; }
    public void setImpact(String impact) { this.impact = impact; }

    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }

    public Long getSubCategoryId() { return subCategoryId; }
    public void setSubCategoryId(Long subCategoryId) { this.subCategoryId = subCategoryId; }

    public String getCiName() { return ciName; }
    public void setCiName(String ciName) { this.ciName = ciName; }

    public Long getCreatedBySpId() { return createdBySpId; }
    public void setCreatedBySpId(Long createdBySpId) { this.createdBySpId = createdBySpId; }

    public Long getTriggeringIncidentId() { return triggeringIncidentId; }
    public void setTriggeringIncidentId(Long triggeringIncidentId) { this.triggeringIncidentId = triggeringIncidentId; }
}
