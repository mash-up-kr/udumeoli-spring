package udumeoli.tripphoto.config

import com.github.benmanes.caffeine.cache.Caffeine
import graphql.ExecutionInput
import graphql.execution.preparsed.PreparsedDocumentEntry
import graphql.execution.preparsed.PreparsedDocumentProvider
import java.time.Duration
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.function.Function

/** Shares parsed operations, while variables, authentication and data fetching run on every request. */
class GraphQlDocumentCache : PreparsedDocumentProvider {
    private val documents =
        Caffeine
            .newBuilder()
            .maximumSize(MAX_ENTRIES)
            .expireAfterWrite(Duration.ofHours(1))
            .build<DocumentKey, PreparsedDocumentEntry>()

    override fun getDocumentAsync(
        executionInput: ExecutionInput,
        parseAndValidateFunction: Function<ExecutionInput, PreparsedDocumentEntry>,
    ): CompletableFuture<PreparsedDocumentEntry> {
        val query = executionInput.query
        // Large one-off operations should not fill the small API server's cache.
        val document =
            if (query.length > MAX_QUERY_LENGTH) {
                parseAndValidateFunction.apply(executionInput)
            } else {
                documents.get(DocumentKey(query, executionInput.locale)) {
                    parseAndValidateFunction.apply(executionInput)
                }
            }
        return CompletableFuture.completedFuture(requireNotNull(document))
    }

    // Validation errors are localized; never reuse another request language's errors.
    private data class DocumentKey(
        val query: String,
        val locale: Locale,
    )

    companion object {
        private const val MAX_ENTRIES = 256L
        private const val MAX_QUERY_LENGTH = 16_384
    }
}
