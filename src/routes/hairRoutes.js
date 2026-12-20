import express from 'express';
import multer from 'multer';
import jwt from 'jsonwebtoken';
import { verifyHairImage } from '../services/ollamaService.js';
import { generateHairReport } from '../services/geminiService.js';
import { saveAssessment } from '../utils/store.js';
import { logError } from '../utils/logger.js';

const router = express.Router();
const JWT_SECRET = process.env.JWT_SECRET || 'vitasyn_secret_key_2025';
const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: 15 * 1024 * 1024 }, // 15MB limit
});

function requireAuthenticatedUser(req, res, next) {
  const authHeader = req.headers.authorization;
  if (!authHeader || !authHeader.startsWith('Bearer ')) {
    return res.status(401).json({
      success: false,
      message: 'Please sign in again before saving your hair report.',
    });
  }

  try {
    const decoded = jwt.verify(authHeader.replace('Bearer ', ''), JWT_SECRET);
    if (!decoded.userId) throw new Error('Authenticated user ID is missing.');
    req.userId = decoded.userId;
    return next();
  } catch {
    return res.status(401).json({
      success: false,
      message: 'Your session is invalid or expired. Please sign in again to save your hair report.',
    });
  }
}

function getAiErrorStatus(error) {
  if ([429, 503, 504].includes(error.statusCode)) return error.statusCode;
  return error.statusCode ? 502 : 500;
}

/**
 * POST /api/hair/verify
 * Checks if the uploaded image or base64 contains human hair/scalp
 */
router.post('/verify', upload.single('image'), async (req, res) => {
  try {
    let imageBuffer = null;

    if (req.file) {
      imageBuffer = req.file.buffer;
    } else if (req.body?.imageBase64) {
      const parts = req.body.imageBase64.split(';base64,');
      if (parts.length === 2) {
        imageBuffer = Buffer.from(parts[1], 'base64');
      } else {
        imageBuffer = Buffer.from(req.body.imageBase64, 'base64');
      }
    }

    if (!imageBuffer) {
      return res.status(400).json({
        success: false,
        isHair: false,
        message: 'No image provided. Please upload a photo or provide base64 data.',
      });
    }

    const verificationResult = await verifyHairImage(imageBuffer);

    return res.json({
      success: true,
      ...verificationResult,
    });
  } catch (error) {
    logError('Hair verification error', error);
    return res.status(getAiErrorStatus(error)).json({
      success: false,
      isHair: false,
      message: 'Server error',
    });
  }
});

/**
 * POST /api/hair/analyze
 * Generates tailored diagnostic report based on yes/no answers + optional description
 */
router.post('/analyze', requireAuthenticatedUser, async (req, res) => {
  try {
    const {
      dryness = 'normal',
      growthRate = 'medium',
      itching = false,
      dandruff = false,
      headLice = false,
      hairFallIntensity,
      hairFallDuration,
      washFrequency,
      oilFrequency,
      scalpType,
      recentTrigger,
      rinseTemperature,
      imageDescription = '',
      hairStage,
      hairStageDescription = '',
      isHairDetected = true,
      language = 'en',
    } = req.body;

    if (!isHairDetected || !Number.isInteger(hairStage) || hairStage < 1 || hairStage > 7) {
      return res.status(400).json({
        success: false,
        message: 'A suitable hair photo with a valid visual stage (1-7) is required.',
      });
    }

    const isValidChoice = (value, options) => options.includes(value);
    if (
      !isValidChoice(dryness, ['dry', 'normal', 'oily']) ||
      !isValidChoice(growthRate, ['fast', 'medium', 'slow']) ||
      typeof itching !== 'boolean' ||
      typeof dandruff !== 'boolean' ||
      typeof headLice !== 'boolean' ||
      !isValidChoice(hairFallIntensity, ['none', 'mild', 'moderate', 'severe']) ||
      !isValidChoice(hairFallDuration, ['under1month', '1to3months', '3to6months', 'over6months']) ||
      !isValidChoice(washFrequency, ['0to1', '2to3', '4to5', '6to7']) ||
      !isValidChoice(oilFrequency, ['never', 'once', '2to3', '4plus']) ||
      !isValidChoice(scalpType, ['dry', 'normal', 'oily', 'unsure']) ||
      typeof recentTrigger !== 'boolean' ||
      !isValidChoice(rinseTemperature, ['cold', 'normal', 'hot'])
    ) {
      return res.status(400).json({
        success: false,
        message: 'Please answer all hair assessment questions.',
      });
    }

    const report = await generateHairReport({
      dryness,
      growthRate,
      itching: Boolean(itching),
      dandruff: Boolean(dandruff),
      headLice: Boolean(headLice),
      hairFallIntensity,
      hairFallDuration,
      washFrequency,
      oilFrequency,
      scalpType,
      recentTrigger,
      rinseTemperature,
      hairStage,
      hairStageDescription,
      imageDescription,
      language,
    });

    // Extract userId from JWT so we can associate this assessment with the user
    const userId = req.userId;

    const assessmentDoc = await saveAssessment({
      userId,
      type: 'hair',
      hairData: {
        dryness,
        growthRate,
        itching: Boolean(itching),
        dandruff: Boolean(dandruff),
        headLice: Boolean(headLice),
        hairFallIntensity,
        hairFallDuration,
        washFrequency,
        oilFrequency,
        scalpType,
        recentTrigger,
        rinseTemperature,
        imageDescription,
        isHairDetected,
        hairStage,
        hairStageDescription,
      },
      scores: {
        overallScore: report.healthScore,
        status: report.condition,
        uniqueResultCode: report.uniqueResultCode,
      },
      generatedReport: report,
      language,
    });

    return res.json({
      success: true,
      assessmentId: assessmentDoc._id,
      report,
    });
  } catch (error) {
    logError('Hair analysis error', error);
    return res.status(getAiErrorStatus(error)).json({
      success: false,
      message: 'Server error',
    });
  }
});

export default router;
