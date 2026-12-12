const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const CROP_TOLERANCE = 0.0001;
const ASPECT_TOLERANCE = 0.04;

export function validateMosaicTiles(
  value: unknown,
  sourceWidth?: number,
  sourceHeight?: number,
): string | null {
  if (!Array.isArray(value) || value.length < 2 || value.length > 100) {
    return "A panorama needs 2 to 100 device tiles";
  }
  if ((sourceWidth === undefined) !== (sourceHeight === undefined)) {
    return "Image dimensions must be supplied together";
  }

  const count = value.length;
  const tiles: Record<string, unknown>[] = [];
  for (let index = 0; index < count; index++) {
    const tile = value[index];
    if (tile === null || typeof tile !== "object" || Array.isArray(tile)) {
      return "Mosaic contains an invalid tile";
    }
    const item = tile as Record<string, unknown>;
    if (typeof item.deviceId !== "string" || !UUID_PATTERN.test(item.deviceId)) {
      return "Mosaic contains an invalid device";
    }
    if (tiles.some((existing) => existing.deviceId === item.deviceId)) {
      return "Mosaic contains a duplicate device";
    }
    if (
      item.tileIndex !== index || item.rowIndex !== 0 || item.columnIndex !== index ||
      !Number.isInteger(item.outputWidth) || (item.outputWidth as number) < 1 ||
      (item.outputWidth as number) > 10000 ||
      !Number.isInteger(item.outputHeight) || (item.outputHeight as number) < 1 ||
      (item.outputHeight as number) > 10000
    ) {
      return "Mosaic contains an invalid tile index or output size";
    }
    const bounds = [item.cropLeft, item.cropTop, item.cropRight, item.cropBottom];
    if (
      bounds.some((bound) => typeof bound !== "number" || !Number.isFinite(bound)) ||
      (item.cropLeft as number) < 0 || (item.cropTop as number) < 0 ||
      (item.cropRight as number) > 1 || (item.cropBottom as number) > 1 ||
      (item.cropLeft as number) >= (item.cropRight as number) ||
      (item.cropTop as number) >= (item.cropBottom as number)
    ) {
      return "Mosaic contains invalid crop bounds";
    }
    tiles.push(item);
  }

  const aspects = tiles.map((tile) => (tile.outputWidth as number) / (tile.outputHeight as number));
  const referenceAspect = aspects.reduce((sum, aspect) => sum + aspect, 0) / count;
  if (aspects.some((aspect) => Math.abs(aspect - referenceAspect) / referenceAspect > ASPECT_TOLERANCE)) {
    return "Mosaic devices must have similar screen aspect ratios";
  }

  if (sourceWidth === undefined || sourceHeight === undefined) return null;
  if (!Number.isInteger(sourceWidth) || !Number.isInteger(sourceHeight) || sourceWidth < 1 || sourceHeight < 1) {
    return "Image dimensions are invalid";
  }

  const sourceAspect = sourceWidth / sourceHeight;
  const gridAspect = count * referenceAspect;
  let visibleLeft = 0;
  let visibleTop = 0;
  let visibleRight = 1;
  let visibleBottom = 1;
  if (sourceAspect > gridAspect) {
    const visibleWidth = gridAspect / sourceAspect;
    visibleLeft = (1 - visibleWidth) / 2;
    visibleRight = visibleLeft + visibleWidth;
  } else if (sourceAspect < gridAspect) {
    const visibleHeight = sourceAspect / gridAspect;
    visibleTop = (1 - visibleHeight) / 2;
    visibleBottom = visibleTop + visibleHeight;
  }
  const visibleWidth = visibleRight - visibleLeft;
  for (let index = 0; index < count; index++) {
    const tile = tiles[index];
    const expected = [
      visibleLeft + visibleWidth * index / count,
      visibleTop,
      visibleLeft + visibleWidth * (index + 1) / count,
      visibleBottom,
    ];
    const actual = [tile.cropLeft, tile.cropTop, tile.cropRight, tile.cropBottom] as number[];
    if (actual.some((bound, position) => Math.abs(bound - expected[position]) > CROP_TOLERANCE)) {
      return "Mosaic crop plan does not match the image and device aspect ratios";
    }
  }
  return null;
}
