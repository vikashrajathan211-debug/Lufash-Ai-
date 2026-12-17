export class LufashBackendError extends Error {
  constructor({
    statusCode = 500,
    code = "INTERNAL_ERROR",
    message = "Internal backend error.",
    retryable = false,
    details = null,
    cause = undefined,
  }) {
    super(message, cause ? { cause } : undefined);
    this.name = this.constructor.name;
    this.statusCode = statusCode;
    this.code = code;
    this.retryable = retryable;
    this.details = details;
  }

  toResponseBody(requestId) {
    return {
      error: {
        code: this.code,
        message: this.message,
        retryable: this.retryable,
        ...(this.details ? { details: this.details } : {}),
        ...(requestId ? { requestId } : {}),
      },
    };
  }
}

export class ValidationError extends LufashBackendError {
  constructor(message, details = null) {
    super({
      statusCode: 400,
      code: "VALIDATION_ERROR",
      message,
      retryable: false,
      details,
    });
  }
}

export class AuthenticationError extends LufashBackendError {
  constructor(message = "Authentication required. Provide a valid Google sign-in token.") {
    super({
      statusCode: 401,
      code: "UNAUTHENTICATED",
      message,
      retryable: false,
    });
  }
}

export class ForbiddenError extends LufashBackendError {
  constructor(message = "You do not have permission to access this resource.") {
    super({
      statusCode: 403,
      code: "FORBIDDEN",
      message,
      retryable: false,
    });
  }
}

export class NotFoundError extends LufashBackendError {
  constructor(message = "Requested resource was not found.") {
    super({
      statusCode: 404,
      code: "NOT_FOUND",
      message,
      retryable: false,
    });
  }
}

export class ConflictError extends LufashBackendError {
  constructor(message = "Operation conflicts with current resource state.") {
    super({
      statusCode: 409,
      code: "STATE_CONFLICT",
      message,
      retryable: false,
    });
  }
}

export class PayloadTooLargeError extends LufashBackendError {
  constructor(message = "Uploaded file exceeds maximum allowed size.") {
    super({
      statusCode: 413,
      code: "PAYLOAD_TOO_LARGE",
      message,
      retryable: false,
    });
  }
}

export class RateLimitError extends LufashBackendError {
  constructor(retryAfterSeconds = 60, message = "Too many requests. Please wait before submitting again.") {
    super({
      statusCode: 429,
      code: "RATE_LIMIT_EXCEEDED",
      message,
      retryable: true,
      details: { retryAfterSeconds },
    });
    this.retryAfterSeconds = retryAfterSeconds;
  }
}

export class BackendNotConfiguredError extends LufashBackendError {
  constructor(
    message = "Video generation is not yet available. Lufash 1.0 GPU model server is not configured on the backend."
  ) {
    super({
      statusCode: 503,
      code: "BACKEND_NOT_CONFIGURED",
      message,
      retryable: false,
    });
  }
}

export class GpuServerError extends LufashBackendError {
  constructor(message = "Lufash 1.0 GPU server returned an error.", { statusCode = 502, retryable = true, cause } = {}) {
    super({
      statusCode,
      code: statusCode === 504 ? "GPU_SERVER_TIMEOUT" : "GPU_SERVER_ERROR",
      message,
      retryable,
      cause,
    });
  }
}

export class InternalBackendError extends LufashBackendError {
  constructor(message = "An internal backend error occurred.", { cause } = {}) {
    super({
      statusCode: 500,
      code: "INTERNAL_ERROR",
      message,
      retryable: false,
      cause,
    });
  }
}

export class ErrorHandler {
  static toHttpError(err, requestId) {
    if (err instanceof LufashBackendError) {
      return {
        statusCode: err.statusCode,
        headers:
          err instanceof RateLimitError
            ? { "Retry-After": String(err.retryAfterSeconds) }
            : {},
        body: err.toResponseBody(requestId),
      };
    }

    const wrapped = new LufashBackendError({
      statusCode: 500,
      code: "INTERNAL_ERROR",
      message: "An unexpected server error occurred.",
      retryable: false,
    });

    return {
      statusCode: wrapped.statusCode,
      headers: {},
      body: wrapped.toResponseBody(requestId),
    };
  }
}
