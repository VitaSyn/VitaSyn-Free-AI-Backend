import assert from 'node:assert/strict';
import test from 'node:test';
import { redactModelNames } from './logger.js';

test('configured model identifiers are replaced with generic aliases', () => {
  const previousVisionModel = process.env.OLLAMA_VISION_MODEL;
  const previousReportModel = process.env.GEMINI_MODEL;
  process.env.OLLAMA_VISION_MODEL = 'private:vision-model';
  process.env.GEMINI_MODEL = 'private-report-model';

  try {
    const result = redactModelNames(
      'failed private:vision-model at /models/private-report-model'
    );

    assert.equal(result, 'failed Model 1 at /models/Model 2');
    assert.equal(result.includes('private:vision-model'), false);
    assert.equal(result.includes('private-report-model'), false);
  } finally {
    if (previousVisionModel === undefined) delete process.env.OLLAMA_VISION_MODEL;
    else process.env.OLLAMA_VISION_MODEL = previousVisionModel;
    if (previousReportModel === undefined) delete process.env.GEMINI_MODEL;
    else process.env.GEMINI_MODEL = previousReportModel;
  }
});
