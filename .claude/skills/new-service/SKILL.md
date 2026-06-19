---
name: new-service
description: >
  Scaffold a new microservice module with hexagonal package structure, build.gradle,
  ArchUnit convention test, and settings.gradle registration. Use this skill whenever the
  user wants to create a new service, add a microservice, scaffold a module, or says things
  like "new service", "create service", "scaffold service", "add microservice", or invokes
  /new-service. Also trigger when the user mentions adding a new bounded context or module
  to the project.
---

# New Service Scaffolding

This skill creates a new microservice by running `scripts/new-service.sh`.

## What the script does

1. Creates the directory structure with hexagonal packages (`model`, `port`, `persistence`, `messaging`, `config`)
2. Generates a `build.gradle` with standard dependencies (Lombok, SLF4J, JUnit, Mockito, AssertJ, ArchUnit, Spring test deps)
3. Registers the new module in `settings.gradle`
4. Creates `ConventionArchTest.java` from the template in `config/archunit/`

## How to use

If the user provides a service name as an argument (e.g. `/new-service order-service`), use it directly. Otherwise, ask for a name before proceeding.

The name must be **kebab-case** (e.g. `order-service`, `billing`, `user-management`). The script converts it to a Java package segment by stripping hyphens (e.g. `order-service` becomes `ro.vspac.orderservice`).

Run the script from the project root:

```bash
bash scripts/new-service.sh <service-name>
```

Show the script output to the user. If the script exits with an error (name already exists, invalid format), relay the error message.
