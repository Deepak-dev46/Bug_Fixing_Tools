package com.rvz.assignmentservice.solver;

/**
 * Problem fact for the TimeFold solver — one eligible, active support
 * personnel with their active ticket count at the moment the solve starts.
 * Built fresh on every /trigger, /trigger-batch, and reassignment-timeout
 * call from SupportPersonnelCapacity + a live count query; never persisted
 * itself.
 */
public class Technician {

    private String supportPersonId;
    private String supportPersonName;
    private int currentWorkload;

    public Technician() {}

    public Technician(String supportPersonId, String supportPersonName, int currentWorkload) {
        this.supportPersonId = supportPersonId;
        this.supportPersonName = supportPersonName;
        this.currentWorkload = currentWorkload;
    }

    public String getSupportPersonId() { return supportPersonId; }
    public void setSupportPersonId(String supportPersonId) { this.supportPersonId = supportPersonId; }

    public String getSupportPersonName() { return supportPersonName; }
    public void setSupportPersonName(String supportPersonName) { this.supportPersonName = supportPersonName; }

    public int getCurrentWorkload() { return currentWorkload; }
    public void setCurrentWorkload(int currentWorkload) { this.currentWorkload = currentWorkload; }

    @Override
    public String toString() {
        return supportPersonName + "(#" + supportPersonId + ")";
    }
}
