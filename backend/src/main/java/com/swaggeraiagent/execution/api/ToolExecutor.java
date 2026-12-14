package com.swaggeraiagent.execution.api;

/** Published execution API. Never throws for expected failures; they are returned as failed results. */
public interface ToolExecutor {

    ToolResult execute(ToolInvocation invocation);
}
