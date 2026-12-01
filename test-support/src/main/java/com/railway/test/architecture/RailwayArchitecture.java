package com.railway.test.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.GeneralCodingRules;

/**
 * The architecture every service follows, as executable rules. A violation fails the build with a message
 * naming the offending class and dependency.
 * <p>
 * Use from a service's test sources:
 * <pre>{@code
 * @AnalyzeClasses(packages = "com.railway.dispatch", importOptions = ImportOption.DoNotIncludeTests.class)
 * class ArchitectureTest {
 *     @ArchTest static final ArchTests railway = ArchTests.in(RailwayArchitecture.class);
 * }
 * }</pre>
 * Package layout per service: {@code api} (HTTP in), {@code service} (+ {@code service.port}), {@code domain},
 * {@code client} (HTTP out), {@code messaging} (Kafka in/out), {@code config}.
 * Annotation and type names are given as strings so this module needs none of those frameworks itself.
 */
public final class RailwayArchitecture {

    private RailwayArchitecture() {
    }

    // --------------------------------------------------------------- layering (dependencies point inward)

    @ArchTest
    public static final ArchRule domainDependsOnNothingOutsideIt = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("..service..", "..api..", "..client..", "..messaging..", "..config..")
            .because("the domain is the core: everything else may depend on it, never the other way round")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule serviceDoesNotDependOnAdapters = noClasses()
            .that().resideInAPackage("..service..")
            .should().dependOnClassesThat().resideInAnyPackage("..api..", "..client..", "..messaging..", "..config..")
            .because("business code declares what it needs (ports, commands); adapters implement or call it (DIP)")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule businessCodeKnowsNothingAboutHttp = noClasses()
            .that().resideInAnyPackage("..domain..", "..service..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.web..", "org.springframework.http..",
                    "jakarta.servlet..")
            .because("business rules must not depend on the transport; throw com.railway.support.error.* instead")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule domainDoesNotUsePublishedContracts = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAPackage("com.railway.common..")
            .because("the domain model must be able to change without changing the wire format, and vice versa")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule controllersGoThroughServices = noClasses()
            .that().resideInAPackage("..api..")
            .should().dependOnClassesThat().areAssignableTo("org.springframework.data.repository.Repository")
            .because("controllers map HTTP; rules and transactions belong to the service layer")
            .allowEmptyShould(true);

    // --------------------------------------------------------------- where things live

    @ArchTest
    public static final ArchRule controllersLiveInApi = classes()
            .that().areAnnotatedWith("org.springframework.web.bind.annotation.RestController")
            .should().resideInAPackage("..api..")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule servicesLiveInService = classes()
            .that().areAnnotatedWith("org.springframework.stereotype.Service")
            .should().resideInAPackage("..service..")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule entitiesLiveInDomain = classes()
            .that().areAnnotatedWith("jakarta.persistence.Entity")
            .should().resideInAPackage("..domain..")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule kafkaListenersLiveInMessaging = methods()
            .that().areAnnotatedWith("org.springframework.kafka.annotation.KafkaListener")
            .should().beDeclaredInClassesThat().resideInAPackage("..messaging..")
            .because("listeners are adapters: decode the message, delegate to a service")
            .allowEmptyShould(true);

    // --------------------------------------------------------------- general hygiene

    @ArchTest
    public static final ArchRule noPackageCycles = slices()
            .matching("com.railway.(*).(*)..")
            .should().beFreeOfCycles()
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule constructorInjectionOnly = GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION
            .because("constructor injection makes dependencies explicit and classes testable without Spring");

    @ArchTest
    public static final ArchRule noStandardStreams = GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    @ArchTest
    public static final ArchRule noJavaUtilLogging = GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;

    /**
     * Extra rule for services that publish events (line-service, dispatch-service): the shared contracts may only
     * appear in the adapters ({@code messaging}, {@code client}, {@code config}); the core works with its own types
     * and domain events, and the adapters translate.
     */
    public static final ArchRule publishedContractsOnlyInAdapters = noClasses()
            .that().resideInAnyPackage("..domain..", "..service..", "..api..")
            .should().dependOnClassesThat().resideInAPackage("com.railway.common..")
            .because("the service's model must not be its wire format; adapters translate (messaging/, client/)")
            .allowEmptyShould(true);
}
