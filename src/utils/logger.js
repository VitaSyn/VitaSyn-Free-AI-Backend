const configuredModels = [
  ['OLLAMA_VISION_MODEL', 'Model 1'],
  ['GEMINI_MODEL', 'Model 2'],
];

export function redactModelNames(message) {
  let redacted = message;

  for (const [environmentKey, alias] of configuredModels) {
    const modelName = process.env[environmentKey]?.trim();
    if (!modelName) continue;

    for (const variant of new Set([modelName, encodeURIComponent(modelName)])) {
      const escaped = variant.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
      redacted = redacted.replace(new RegExp(escaped, 'gi'), alias);
    }
  }

  return redacted;
}

function getErrorDetails(error) {
  if (error instanceof Error) return error.stack || error.message;
  if (typeof error === 'string') return error;

  try {
    return JSON.stringify(error);
  } catch {
    return String(error);
  }
}

export function logError(context, error) {
  console.error(`${context}: ${redactModelNames(getErrorDetails(error))}`);
}

export function logWarning(context, error) {
  console.warn(`${context}: ${redactModelNames(getErrorDetails(error))}`);
}
