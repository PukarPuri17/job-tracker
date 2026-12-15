package com.pukarpuri.jobtracker.application;

import com.pukarpuri.jobtracker.sponsor.SponsorLookup;
import com.pukarpuri.jobtracker.sponsor.SponsorService;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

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

    public List<ApplicationResponse> list(Long userId, ApplicationStatus status) {
        List<JobApplication> found = status == null
                ? repository.findByUserId(userId, NEWEST_FIRST)
                : repository.findByUserIdAndStatus(userId, status, NEWEST_FIRST);
        return toResponses(found);
    }

    public List<ApplicationResponse> search(Long userId, String query) {
        return toResponses(repository.search(userId, query.trim()));
    }

    public ApplicationResponse get(Long userId, Long id) {
        return toResponse(find(userId, id));
    }

    @Transactional
    public ApplicationResponse create(Long userId, ApplicationRequest request) {
        JobApplication application = new JobApplication(userId, request.company().trim(), request.role().trim(), request.status());
        apply(request, application);
        return toResponse(repository.save(application));
    }

    @Transactional
    public ApplicationResponse update(Long userId, Long id, ApplicationRequest request) {
        JobApplication application = find(userId, id);
        application.setCompany(request.company().trim());
        application.setRole(request.role().trim());
        application.setStatus(request.status());
        apply(request, application);
        return toResponse(repository.saveAndFlush(application));
    }

    @Transactional
    public void delete(Long userId, Long id) {
        repository.delete(find(userId, id));
    }

    /** One batched sponsor lookup for the whole list, not one per row (an N+1 query pattern). */
    private List<ApplicationResponse> toResponses(List<JobApplication> found) {
        Map<String, SponsorLookup> lookups = sponsors.lookupAll(found.stream().map(JobApplication::getCompany).toList());
        return found.stream().map(a -> ApplicationResponse.from(a, lookups.get(a.getCompany()))).toList();
    }

    /** Every response carries the company's H-1B sponsorship summary. */
    private ApplicationResponse toResponse(JobApplication application) {
        return ApplicationResponse.from(application, sponsors.lookup(application.getCompany()));
    }

    /** Someone else's application gives the same 404 as a missing one, so ids of other users' data are not revealed. */
    private JobApplication find(Long userId, Long id) {
        return repository.findByIdAndUserId(id, userId).orElseThrow(() -> new ApplicationNotFoundException(id));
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
