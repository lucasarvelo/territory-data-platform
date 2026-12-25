package com.lucasarvelo.territory.job;

/** Launches a named Spring Batch job with a trigger source and returns whether it completed. */
public interface PipelineJobRunner {

    boolean runJob(String jobName, String trigger);
}
