export const HAIR_STAGE_LABELS = {
  1: 'Full hair',
  2: 'Hair with small gaps',
  3: 'Hair with medium gaps',
  4: 'Small bald areas',
  5: 'Medium bald areas',
  6: 'Almost completely bald, with sparse hair remaining',
  7: 'No visible hair (fully bald)',
};

export function calculateHairStageScore(stage) {
  if (!Number.isInteger(stage) || stage < 1 || stage > 7) {
    throw new RangeError('Hair stage must be an integer from 1 to 7.');
  }
  return Math.round(((7 - stage) / 6) * 40);
}

export function calculateHairWellnessScore({
  hairStage,
  dryness,
  growthRate,
  itching,
  dandruff,
  headLice,
  hairFallIntensity = 'none',
  hairFallDuration = 'under1month',
}) {
  const symptomDeductions =
    (dryness === 'dry' ? 10 : dryness === 'oily' ? 8 : 0) +
    (growthRate === 'slow' ? 12 : 0) +
    (itching ? 14 : 0) +
    (dandruff ? 18 : 0) +
    (headLice ? 24 : 0) +
    ({ none: 0, mild: 5, moderate: 10, severe: 15 }[hairFallIntensity] || 0) +
    (hairFallIntensity === 'none'
      ? 0
      : { under1month: 0, '1to3months': 0, '3to6months': 2, over6months: 4 }[hairFallDuration] || 0);
  const symptomScore = Math.round(Math.max(0, 100 - symptomDeductions) * 0.6);
  const hairStageScore = calculateHairStageScore(hairStage);

  return {
    symptomScore,
    hairStageScore,
    healthScore: symptomScore + hairStageScore,
  };
}
