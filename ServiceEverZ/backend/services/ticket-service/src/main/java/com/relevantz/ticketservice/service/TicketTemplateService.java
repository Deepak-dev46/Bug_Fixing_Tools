package com.relevantz.ticketservice.service;
 
import java.util.List;
 
import org.springframework.stereotype.Service;
 
import com.relevantz.ticketservice.dto.SaveTemplateRequest;
import com.relevantz.ticketservice.model.TicketTemplate;
import com.relevantz.ticketservice.repository.TicketTemplateRepository;
 
@Service
public class TicketTemplateService {
 
    private final TicketTemplateRepository repo;
 
    public TicketTemplateService(TicketTemplateRepository repo) {
        this.repo = repo;
    }
 
    public TicketTemplate save(SaveTemplateRequest req) {
        if (req.getRequesterId() == null) {
            throw new IllegalArgumentException("requesterId is required");
        }
        if (req.getTemplateName() == null || req.getTemplateName().isBlank()) {
            throw new IllegalArgumentException("templateName is required");
        }
 
        TicketTemplate t = new TicketTemplate();
        t.setRequesterId(req.getRequesterId());
        t.setTemplateName(req.getTemplateName().trim());
        t.setTypeId(req.getTypeId());
        t.setTypeName(req.getTypeName()); 
        t.setCategoryId(req.getCategoryId());
        t.setCategoryName(req.getCategoryName());
        t.setSubCategoryId(req.getSubCategoryId());
        t.setSubCategoryName(req.getSubCategoryName());
        t.setItemId(req.getItemId());
        t.setItemName(req.getItemName());
        t.setPriorityId(req.getPriorityId());
        t.setPriorityName(req.getPriorityName());
        t.setProjectId(req.getProjectId());
        t.setMobileNumber(req.getMobileNumber());
        t.setDescription(req.getDescription());
        t.setLocation(req.getLocation());
 
        return repo.save(t);
    }
 
    // Scoped by requesterId — a user can only ever list their own templates.
    public List<TicketTemplate> listForRequester(String requesterId) {
        return repo.findByRequesterIdOrderByCreatedAtDesc(requesterId);
    }
 
    // Scoped by requesterId — deleting someone else's template silently no-ops
    // (returns false) rather than allowing an ID-guessing attack to succeed.
    public boolean delete(Long templateId, String requesterId) {
        return repo.findByTemplateIdAndRequesterId(templateId, requesterId)
                .map(t -> { repo.delete(t); return true; })
                .orElse(false);
    }
}
 
 