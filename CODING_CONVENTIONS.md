# Coding Conventions

- Use Java 17 features where appropriate.
- Package structure: controllers, services, repositories, models, configuration.
- Use @Service, @Repository, @RestController, and @Configuration annotations as appropriate.
- Exception handling via @ControllerAdvice.
- Configuration and business logic must be separated.
- Use constructor injection for dependencies.
- Use snake_case for database columns, camelCase for Java fields.
- All database operations must be transactional where consistency is required.
