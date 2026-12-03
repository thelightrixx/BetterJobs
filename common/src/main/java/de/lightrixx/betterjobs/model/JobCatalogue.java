package de.lightrixx.betterjobs.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class JobCatalogue {
    private final Map<String, JobDefinition> jobs;

    public JobCatalogue(Collection<JobDefinition> definitions) {
        if (definitions.size() > 100) throw new IllegalArgumentException("Höchstens 100 Berufe sind erlaubt.");
        var values = new LinkedHashMap<String, JobDefinition>();
        for (JobDefinition job : definitions) {
            if (values.putIfAbsent(job.id(), job) != null) {
                throw new IllegalArgumentException("Doppelte Job-ID: " + job.id());
            }
        }
        jobs = Collections.unmodifiableMap(values);
    }

    public Optional<JobDefinition> find(String id) {
        return Optional.ofNullable(jobs.get(id));
    }

    public List<JobDefinition> available() {
        return jobs.values().stream().filter(JobDefinition::enabled).toList();
    }

    public String displayName(String id) {
        return find(id).map(JobDefinition::name).orElse(id + " (Definition entfernt)");
    }
}
