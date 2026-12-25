package com.lucasarvelo.territory.runner;

import com.lucasarvelo.territory.job.PipelineJobRunner;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BatchJobCommandRunnerTest {

    @Test
    void exitsZeroWhenSelectedJobCompletes() {
        PipelineJobRunner jobRunner = mock(PipelineJobRunner.class);
        when(jobRunner.runJob("buildMartsJob", "SCDF")).thenReturn(true);
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.batch.job.name", "buildMartsJob")
                .withProperty("pipeline.trigger", "SCDF");

        BatchJobCommandRunner runner = new BatchJobCommandRunner(jobRunner, env, mock(ApplicationContext.class));
        runner.run();

        assertEquals(0, runner.exitCode());
        verify(jobRunner).runJob("buildMartsJob", "SCDF");
    }

    @Test
    void exitsOneWhenJobFailsOrIsUnknown() {
        PipelineJobRunner jobRunner = mock(PipelineJobRunner.class);
        MockEnvironment env = new MockEnvironment().withProperty("spring.batch.job.name", "ingestCompaniesJob");
        when(jobRunner.runJob("ingestCompaniesJob", "MANUAL")).thenReturn(false);

        BatchJobCommandRunner runner = new BatchJobCommandRunner(jobRunner, env, mock(ApplicationContext.class));
        runner.run();
        assertEquals(1, runner.exitCode());

        PipelineJobRunner throwingRunner = mock(PipelineJobRunner.class);
        when(throwingRunner.runJob("nopeJob", "MANUAL")).thenThrow(new IllegalArgumentException("Unknown job"));
        BatchJobCommandRunner badRunner = new BatchJobCommandRunner(throwingRunner,
                new MockEnvironment().withProperty("spring.batch.job.name", "nopeJob"), mock(ApplicationContext.class));
        badRunner.run();
        assertEquals(1, badRunner.exitCode());
    }

    @Test
    void exitsTwoWithoutJobName() {
        PipelineJobRunner jobRunner = mock(PipelineJobRunner.class);
        BatchJobCommandRunner runner = new BatchJobCommandRunner(jobRunner, new MockEnvironment(), mock(ApplicationContext.class));
        runner.run();
        assertEquals(2, runner.exitCode());
        verifyNoInteractions(jobRunner);
    }
}
