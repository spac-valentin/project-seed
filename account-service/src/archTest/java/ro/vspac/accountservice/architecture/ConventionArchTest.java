package ro.vspac.accountservice.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.List;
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
  static final ArchRule ports_must_not_depend_on_adapters =
      noClasses()
          .that()
          .resideInAPackage("..port..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..persistence..", "..messaging..", "..config..")
          .as("Port interfaces must not depend on adapter implementations")
          .allowEmptyShould(true);

  // --- Feature slices reach infrastructure through ports only ---

  @ArchTest
  static final ArchRule feature_services_must_depend_on_ports_not_adapters =
      noClasses()
          .that()
          .haveSimpleNameEndingWith("Service")
          .and()
          .resideOutsideOfPackages("..persistence..", "..messaging..", "..config..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..persistence..", "..messaging..", "..config..")
          .as(
              "Feature services must reach persistence/messaging through outbound port"
                  + " interfaces in port/, never adapter implementations")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule controllers_must_not_bypass_feature_services =
      noClasses()
          .that()
          .haveSimpleNameEndingWith("Controller")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..persistence..", "..messaging..", "..port..")
          .as(
              "Controllers call their feature service; they must not touch adapters or"
                  + " outbound ports directly")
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

  @ArchTest
  static final ArchRule no_optional_parameters =
      noMethods()
          .should()
          .haveRawParameterTypes(
              new DescribedPredicate<List<JavaClass>>("including Optional") {
                @Override
                public boolean test(List<JavaClass> paramTypes) {
                  return paramTypes.stream().anyMatch(c -> c.isAssignableTo(Optional.class));
                }
              })
          .as("Optional must only be used as return type, not as a method parameter")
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

  // --- No "Impl" suffix — name after the use-case/role instead ---

  @ArchTest
  static final ArchRule no_impl_suffix =
      noClasses()
          .that()
          .haveSimpleNameNotEndingWith("MapperImpl")
          .should()
          .haveSimpleNameEndingWith("Impl")
          .as(
              "Do not suffix classes with 'Impl' — name after the use-case/role instead"
                  + " (e.g. 'CreateOrderService', not 'OrderServiceImpl'). Generated MapStruct"
                  + " mapper impls are exempt — they're tool-authored, not hand-named (the"
                  + " @Generated annotation MapStruct adds has source-only retention, so it"
                  + " can't be checked here — filter by name instead).");

  // --- Domain exceptions must be unchecked ---

  @ArchTest
  static final ArchRule domain_exceptions_must_extend_runtime_exception =
      classes()
          .that()
          .resideInAPackage("..exception..")
          .and()
          .haveSimpleNameEndingWith("Exception")
          .should()
          .beAssignableTo(RuntimeException.class)
          .as(
              "Domain exceptions must be unchecked — extend RuntimeException, not a checked"
                  + " Exception")
          .allowEmptyShould(true);

  // --- Transaction boundaries live on the persistence adapter, not the service ---

  @ArchTest
  static final ArchRule feature_services_must_not_be_transactional =
      noMethods()
          .that()
          .areDeclaredInClassesThat()
          .haveSimpleNameEndingWith("Service")
          .should()
          .beAnnotatedWith("org.springframework.transaction.annotation.Transactional")
          .as(
              "Feature services must not be annotated with @Transactional — transaction"
                  + " boundaries belong on the persistence adapter implementation")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule feature_services_must_not_be_transactional_at_class_level =
      noClasses()
          .that()
          .haveSimpleNameEndingWith("Service")
          .should()
          .beAnnotatedWith("org.springframework.transaction.annotation.Transactional")
          .as(
              "Feature services must not be annotated with @Transactional at class level —"
                  + " transaction boundaries belong on the persistence adapter implementation")
          .allowEmptyShould(true);

  // --- Aggregate roots extend AggregateRoot and must not be records ---

  @ArchTest
  static final ArchRule aggregate_roots_must_not_be_records =
      classes()
          .that(areAggregateRoots())
          .should(notBeARecord())
          .as(
              "Aggregate roots extend AggregateRoot and must be plain immutable classes, not"
                  + " records — records cannot extend a base class")
          .allowEmptyShould(true);

  private static DescribedPredicate<JavaClass> areAggregateRoots() {
    return new DescribedPredicate<JavaClass>("extend AggregateRoot") {
      @Override
      public boolean test(JavaClass javaClass) {
        return javaClass.getAllRawSuperclasses().stream()
            .anyMatch(superclass -> superclass.getSimpleName().equals("AggregateRoot"));
      }
    };
  }

  private static ArchCondition<JavaClass> notBeARecord() {
    return new ArchCondition<JavaClass>("not be a record") {
      @Override
      public void check(JavaClass javaClass, ConditionEvents events) {
        boolean satisfied = !javaClass.isRecord();
        String message =
            javaClass.getFullName() + (satisfied ? " is not a record" : " is a record");
        events.add(new SimpleConditionEvent(javaClass, satisfied, message));
      }
    };
  }

  // --- General coding rules ---

  @ArchTest static final ArchRule no_standard_streams = NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

  @ArchTest
  static final ArchRule no_java_util_logging =
      NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING.as("Use SLF4J for logging, not java.util.logging");
}
