# syntax=docker/dockerfile:1
# receipt-function in the official AWS Lambda Java 25 image. The image contains the Lambda Runtime
# Interface Emulator, so the function can be invoked locally at
#   POST http://receipt-function:8080/2015-03-31/functions/function/invocations
# Build context: ./backend (needs the parent POM and the Maven wrapper).

FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY . .
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    chmod +x mvnw && ./mvnw -B -q -pl receipt-function -am package -DskipTests

FROM public.ecr.aws/lambda/java:25
COPY --from=build /workspace/receipt-function/target/receipt-function.jar ${LAMBDA_TASK_ROOT}/lib/
CMD ["com.campuseats.receipt.ReceiptHandler::handleRequest"]
