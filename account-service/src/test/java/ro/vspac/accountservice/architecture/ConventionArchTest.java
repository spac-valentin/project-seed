package ro.vspac.accountservice.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

/**
 * ArchUnit tests enforcing code conventions.
 *
 * <p>Rules that scan a specific package (model/, port/) or a specific element kind (fields) carry
 * {@code .allowEmptyShould(true)}. Without it, ArchUnit fails the rule outright with "failed to
 * check any classes" whenever nothing in scope currently matches — the normal state for a freshly
 * scaffolded service with no persistence/messaging code yet, or even zero fields anywhere before
 * the first feature lands. Don't remove these thinking they're leftover cruft; remove them only if
 * you also intentionally want the rule to fail loudly on an empty scope.
 */
@AnalyzeClasses(
    packages = "ro.vspac.accountservice",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ConventionArchTest {

  // --- Domain model purity ---

  @ArchTest
  static final ArchRule domain_model_must_not_depend_on_spring =
      noClasses()
          .that()
          .resideInAPackage("..model..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework..", "jakarta.persistence..", "jakarta.validation..")
          .as("Domain model must not depend on Spring, JPA, or validation frameworks")
          .allowEmptyShould(true);

  // --- Port direction ---

  @ArchTest
  static final ArchRule services_must_not_depend_on_adapters =
      noClasses()
          .that()
          .resideInAPackage("..port..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..persistence..", "..messaging..", "..config..")
          .as("Port interfaces must not depend on adapter implementations")
          .allowEmptyShould(true);

  // --- Constructor injection only ---

  @ArchTest
  static final ArchRule no_field_injection =
      noFields()
          .should()
          .beAnnotatedWith(Autowired.class)
          .as("Use constructor injection, not field injection (@Autowired on fields)")
          .allowEmptyShould(true);

  // --- No @Component/@Service scanning ---

  @ArchTest
  static final ArchRule no_component_annotation =
      noClasses()
          .should()
          .beAnnotatedWith(Component.class)
          .as("Use @Configuration + @Bean wiring instead of @Component scanning");

  @ArchTest
  static final ArchRule no_service_annotation =
      noClasses()
          .should()
          .beAnnotatedWith(Service.class)
          .as("Use @Configuration + @Bean wiring instead of @Service scanning");

  // --- Optional must not be used as field or parameter ---

  @ArchTest
  static final ArchRule no_optional_fields =
      noFields()
          .should()
          .haveRawType(Optional.class)
          .as("Optional must only be used as return type, not as a field")
          .allowEmptyShould(true);

  // --- Outbound ports must be suffixed with Port ---

  @ArchTest
  static final ArchRule outbound_ports_must_be_suffixed =
      classes()
          .that()
          .resideInAPackage("..port..")
          .should()
          .haveSimpleNameEndingWith("Port")
          .as("Outbound port interfaces must be suffixed with 'Port'")
          .allowEmptyShould(true);

  // --- No Pageable in domain layer ---

  @ArchTest
  static final ArchRule no_pageable_in_domain =
      noClasses()
          .that()
          .resideInAPackage("..model..")
          .should()
          .dependOnClassesThat()
          .areAssignableTo(Pageable.class)
          .as("Do not leak Spring Pageable into the domain layer")
          .allowEmptyShould(true);

  // --- General coding rules ---

  @ArchTest static final ArchRule no_standard_streams = NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

  @ArchTest
  static final ArchRule no_java_util_logging =
      NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING.as("Use SLF4J for logging, not java.util.logging");
}
