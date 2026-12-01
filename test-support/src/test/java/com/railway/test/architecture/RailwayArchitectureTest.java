package com.railway.test.architecture;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;

import org.junit.jupiter.api.Test;

/**
 * Proves the rules have teeth: each one must reject the deliberately broken sample code and accept the clean one.
 * (A rule that can never fail gives false confidence.) Sample packages mirror the real layout,
 * {@code com.railway.<service>.<layer>}, so the slice-based cycle rule sees the same structure.
 */
class RailwayArchitectureTest {

    private static final JavaClasses BAD = new ClassFileImporter().importPackages("com.railway.archbad");
    private static final JavaClasses GOOD = new ClassFileImporter().importPackages("com.railway.archgood");

    private static void assertViolation(ArchRule rule, String offender) {
        assertThatThrownBy(() -> rule.check(BAD)).isInstanceOf(AssertionError.class).hasMessageContaining(offender);
    }

    @Test
    void domainDependingOnTheWebLayerIsCaught() {
        assertViolation(RailwayArchitecture.domainDependsOnNothingOutsideIt, "archbad.domain.Order");
    }

    @Test
    void serviceUsingAConcreteClientIsCaught() {
        assertViolation(RailwayArchitecture.serviceDoesNotDependOnAdapters, "archbad.service.OrderService");
    }

    @Test
    void packageCycleIsCaught() {
        assertViolation(RailwayArchitecture.noPackageCycles, "Cycle detected");
    }

    @Test
    void fieldInjectionAndSystemOutAreCaught() {
        assertViolation(RailwayArchitecture.constructorInjectionOnly, "inventory");
        assertViolation(RailwayArchitecture.noStandardStreams, "System.out");
    }

    @Test
    void cleanPortsAndAdaptersCodePassesEveryRule() {
        for (ArchRule rule : new ArchRule[] {
                RailwayArchitecture.domainDependsOnNothingOutsideIt, RailwayArchitecture.serviceDoesNotDependOnAdapters,
                RailwayArchitecture.businessCodeKnowsNothingAboutHttp, RailwayArchitecture.domainDoesNotUsePublishedContracts,
                RailwayArchitecture.controllersGoThroughServices, RailwayArchitecture.noPackageCycles,
                RailwayArchitecture.constructorInjectionOnly, RailwayArchitecture.noStandardStreams,
                RailwayArchitecture.noJavaUtilLogging, RailwayArchitecture.publishedContractsOnlyInAdapters}) {
            assertThatCode(() -> rule.check(GOOD)).as(rule.getDescription()).doesNotThrowAnyException();
        }
    }
}
