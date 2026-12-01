package com.pukarpuri.jobtracker.application;

/** Where a job application stands in the hiring process. */
public enum ApplicationStatus {
    SAVED,
    APPLIED,
    INTERVIEWING,
    OFFER,
    REJECTED,
    WITHDRAWN
}
