import assert from 'node:assert/strict';
import test from 'node:test';
import { calculateHairStageScore, calculateHairWellnessScore } from './hairScoring.js';

test('hair stage score assigns 40 points to stage 1 and 0 to stage 7', () => {
  assert.equal(calculateHairStageScore(1), 40);
  assert.equal(calculateHairStageScore(7), 0);
  assert.deepEqual(
    [1, 2, 3, 4, 5, 6, 7].map(calculateHairStageScore),
    [40, 33, 27, 20, 13, 7, 0]
  );
});

test('wellness index combines hair stage out of 40 with symptoms out of 60', () => {
  const result = calculateHairWellnessScore({
    hairStage: 1,
    dryness: 'normal',
    growthRate: 'medium',
    itching: false,
    dandruff: false,
    headLice: false,
  });

  assert.deepEqual(result, { symptomScore: 60, hairStageScore: 40, healthScore: 100 });
});

test('wellness index accounts for reported hair-fall intensity and duration', () => {
  const result = calculateHairWellnessScore({
    hairStage: 1,
    dryness: 'normal',
    growthRate: 'medium',
    itching: false,
    dandruff: false,
    headLice: false,
    hairFallIntensity: 'severe',
    hairFallDuration: 'over6months',
  });

  assert.deepEqual(result, { symptomScore: 49, hairStageScore: 40, healthScore: 89 });
});

test('duration does not reduce the wellness score when hair fall is absent', () => {
  const result = calculateHairWellnessScore({
    hairStage: 1,
    dryness: 'normal',
    growthRate: 'medium',
    itching: false,
    dandruff: false,
    headLice: false,
    hairFallIntensity: 'none',
    hairFallDuration: 'over6months',
  });

  assert.deepEqual(result, { symptomScore: 60, hairStageScore: 40, healthScore: 100 });
});

test('wellness scoring rejects an invalid hair stage', () => {
  assert.throws(() => calculateHairStageScore(8), RangeError);
});
