CREATE INDEX "DocumentChunk_documentId_chunkIndex_idx"
    ON "DocumentChunk" ("documentId", "chunkIndex");
CREATE INDEX "QuizAttempt_quizId_userId_completedAt_idx"
    ON "QuizAttempt" ("quizId", "userId", "completedAt" DESC);
CREATE INDEX "Document_userId_createdAt_idx"
    ON "Document" ("userId", "createdAt" DESC);
