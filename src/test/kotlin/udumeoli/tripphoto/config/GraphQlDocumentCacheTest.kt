package udumeoli.tripphoto.config

import graphql.ExecutionInput
import graphql.GraphQL
import graphql.execution.preparsed.PreparsedDocumentEntry
import graphql.execution.preparsed.PreparsedDocumentProvider
import graphql.parser.Parser
import graphql.schema.idl.RuntimeWiring
import graphql.schema.idl.SchemaGenerator
import graphql.schema.idl.SchemaParser
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class GraphQlDocumentCacheTest {
    @Test
    fun `cached operations still execute with each request's variables and user context`() {
        val parses = AtomicInteger()
        val graphQl = graphQl(parses)
        val query = "query Echo(\$value: String!) { echo(value: \$value) }"

        val first = graphQl.execute(input(query, "first", "one"))
        val second = graphQl.execute(input(query, "second", "two"))
        val missingVariable = graphQl.execute(ExecutionInput.newExecutionInput().query(query).locale(Locale.ENGLISH))

        assertThat(first.getData<Map<String, String>>()).containsEntry("echo", "first:one")
        assertThat(second.getData<Map<String, String>>()).containsEntry("echo", "second:two")
        assertThat(missingVariable.errors).isNotEmpty()
        assertThat(parses.get()).isEqualTo(1)
    }

    @Test
    fun `validation errors are cached separately for each language`() {
        val parses = AtomicInteger()
        val graphQl = graphQl(parses)
        val query = "{ unknownField }"

        listOf(Locale.ENGLISH, Locale.KOREAN, Locale.ENGLISH).forEach { locale ->
            val result = graphQl.execute(ExecutionInput.newExecutionInput().query(query).locale(locale))
            assertThat(result.errors).isNotEmpty()
        }

        assertThat(parses.get()).isEqualTo(2)
    }

    @Test
    fun `concurrent requests parse the same operation only once`() {
        val cache = GraphQlDocumentCache()
        val parses = AtomicInteger()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val input = ExecutionInput.newExecutionInput().query("{ echo }").build()
        val requests =
            (1..8).map {
                CompletableFuture.supplyAsync {
                    cache
                        .getDocumentAsync(input) {
                            started.countDown()
                            check(release.await(10, TimeUnit.SECONDS))
                            parses.incrementAndGet()
                            PreparsedDocumentEntry(Parser.parse(input.query))
                        }.join()
                }
            }
        try {
            check(started.await(10, TimeUnit.SECONDS))
        } finally {
            release.countDown()
        }
        requests.forEach { it.get(10, TimeUnit.SECONDS) }

        assertThat(parses.get()).isEqualTo(1)
    }

    @Test
    fun `large operations execute without occupying the document cache`() {
        val parses = AtomicInteger()
        val graphQl = graphQl(parses)
        val query = "query Echo(\$value: String!) { echo(value: \$value) }" + " ".repeat(20_000)

        repeat(2) {
            assertThat(graphQl.execute(input(query, "user", "value")).errors).isEmpty()
        }

        assertThat(parses.get()).isEqualTo(2)
    }

    private fun graphQl(parses: AtomicInteger): GraphQL {
        val types = SchemaParser().parse("type Query { echo(value: String!): String! }")
        val wiring =
            RuntimeWiring
                .newRuntimeWiring()
                .type("Query") { type ->
                    type.dataFetcher("echo") { env ->
                        "${env.graphQlContext.get<String>("viewer")}:${env.getArgument<String>("value")}"
                    }
                }.build()
        val cache = GraphQlDocumentCache()
        val provider =
            PreparsedDocumentProvider { input, parseAndValidate ->
                cache.getDocumentAsync(input) {
                    parses.incrementAndGet()
                    parseAndValidate.apply(it)
                }
            }
        return GraphQL
            .newGraphQL(SchemaGenerator().makeExecutableSchema(types, wiring))
            .preparsedDocumentProvider(provider)
            .build()
    }

    private fun input(
        query: String,
        viewer: String,
        value: String,
    ): ExecutionInput =
        ExecutionInput
            .newExecutionInput()
            .query(query)
            .locale(Locale.ENGLISH)
            .variables(mapOf("value" to value))
            .graphQLContext(mapOf("viewer" to viewer))
            .build()
}
