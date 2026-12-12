import { validateMosaicTiles } from "./mosaicValidation.ts";

const DEVICE_IDS = [
  "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
  "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
];

function tiles(sourceWidth: number, sourceHeight: number) {
  const aspect = 1080 / 2400;
  const sourceAspect = sourceWidth / sourceHeight;
  const gridAspect = 2 * aspect;
  let left = 0;
  let top = 0;
  let right = 1;
  let bottom = 1;
  if (sourceAspect > gridAspect) {
    const width = gridAspect / sourceAspect;
    left = (1 - width) / 2;
    right = left + width;
  } else if (sourceAspect < gridAspect) {
    const height = sourceAspect / gridAspect;
    top = (1 - height) / 2;
    bottom = top + height;
  }
  const visibleWidth = right - left;
  return DEVICE_IDS.map((deviceId, index) => ({
    deviceId,
    tileIndex: index,
    rowIndex: 0,
    columnIndex: index,
    cropLeft: left + visibleWidth * index / 2,
    cropTop: top,
    cropRight: left + visibleWidth * (index + 1) / 2,
    cropBottom: bottom,
    outputWidth: 1080,
    outputHeight: 2400,
  }));
}

Deno.test("accepts an aspect-aware panorama crop plan", () => {
  const plan = tiles(2400, 1080);
  if (validateMosaicTiles(plan, 2400, 1080) !== null) throw new Error("Valid crop plan rejected");
  if (validateMosaicTiles(plan) !== null) throw new Error("Valid tile structure rejected");
});

Deno.test("rejects crop coordinates inconsistent with the source image", () => {
  const plan = tiles(2400, 1080);
  plan[0].cropLeft = 0;
  if (!validateMosaicTiles(plan, 2400, 1080)) throw new Error("Inconsistent crop plan accepted");
});

Deno.test("rejects duplicate devices and mismatched tile indexes", () => {
  const duplicate = tiles(2400, 1080);
  duplicate[1].deviceId = duplicate[0].deviceId;
  if (!validateMosaicTiles(duplicate)) throw new Error("Duplicate device accepted");

  const badIndex = tiles(2400, 1080);
  badIndex[1].columnIndex = 0;
  if (!validateMosaicTiles(badIndex)) throw new Error("Invalid tile index accepted");
});
