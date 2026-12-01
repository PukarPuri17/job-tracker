package com.pukarpuri.jobtracker.application;

import com.pukarpuri.jobtracker.sponsor.SponsorService;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class JobApplicationService {

    // Newest first, so the list reads like a timeline of the job search.
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final JobApplicationRepository repository;
    private final SponsorService sponsors;

    public JobApplicationService(JobApplicationRepository repository, SponsorService sponsors) {
        this.repository = repository;
        this.sponsors = sponsors;
    }

    public List<ApplicationResponse> list(ApplicationStatus status) {
        List<JobApplication> found = status == null
                ? repository.findAll(NEWEST_FIRST)
                : repository.findByStatus(status, NEWEST_FIRST);
        return found.stream().map(this::toResponse).toList();
    }

    public ApplicationResponse get(Long id) {
        return toResponse(find(id));
    }

    @Transactional
    public ApplicationResponse create(ApplicationRequest request) {
        JobApplication application = new JobApplication(request.company(), request.role(), request.status());
        apply(request, application);
        return toResponse(repository.save(application));
    }

    @Transactional
    public ApplicationResponse update(Long id, ApplicationRequest request) {
        JobApplication application = find(id);
        application.setCompany(request.company());
        application.setRole(request.role());
        application.setStatus(request.status());
        apply(request, application);
        return toResponse(repository.saveAndFlush(application));
    }

    @Transactional
    public void delete(Long id) {
        repository.delete(find(id));
    }

    /** Every response carries the company's H-1B sponsorship summary. */
    private ApplicationResponse toResponse(JobApplication application) {
        return ApplicationResponse.from(application, sponsors.lookup(application.getCompany()));
    }

    private JobApplication find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ApplicationNotFoundException(id));
    }

    private static void apply(ApplicationRequest request, JobApplication application) {
        application.setLocation(blankToNull(request.location()));
        application.setJobUrl(blankToNull(request.jobUrl()));
        application.setAppliedDate(request.appliedDate());
        application.setNotes(blankToNull(request.notes()));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
