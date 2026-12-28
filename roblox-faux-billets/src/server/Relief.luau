--!strict
-- Vallée autour de la ville : collines, montagnes enneigées, lac, rivière et sol des routes.
-- Tout est calculé une fois au démarrage sur une grille de 4 studs, puis écrit dans le terrain.
local ReplicatedStorage = game:GetService("ReplicatedStorage")
local Config = require(ReplicatedStorage.Shared.Config)

local Relief = {}

local M = Enum.Material
local CELL = 4
local HALF_X, HALF_Z = 840, 800
local NX, NZ = HALF_X * 2 // CELL, HALF_Z * 2 // CELL
local WATER = -2.6
Relief.WATER = WATER

-- Zones plates : centre x, z, demi-tailles, fondu vers les collines
local FLAT = {
	{ -505, 0, 90, 105, 40 }, { 60, 420, 118, 118, 30 }, { 240, -395, 115, 62, 40 }, { -318, -330, 22, 26, 25 },
}
local FIELDS = { -- champs de la ferme
	{ 160, -420, 28, 30, M.Ground }, { 224, -420, 28, 30, M.LeafyGrass }, { 160, -362, 28, 22, M.Sandstone },
}
-- Lac, rivière, étang : points suivis avec leur largeur
local WATERWAY = { { -430, -330, 88 }, { -412, -215, 24 }, { -385, -130, 18 }, { -368, -50, 17 }, { -370, 50, 17 }, { -396, 150, 20 }, { -436, 230, 26 }, { -446, 300, 56 } }

local heights: { number } = {}
local kinds: { Enum.Material } = {}
local roadGap: { number } = {}
local waterGap: { number } = {}

local function index(i: number, j: number): number
	return i * NZ + j + 1
end
local function smooth(a: number, b: number, v: number): number
	local t = math.clamp((v - a) / (b - a), 0, 1)
	return t * t * (3 - 2 * t)
end
-- 1 au pied des sommets : la vallée est un rectangle aux coins ronds
function Relief.edge(x: number, z: number): number
	return ((math.abs(x) / 680) ^ 4 + (math.abs(z) / 640) ^ 4) ^ 0.25
end

-- Note dans la grille la distance au tracé le plus proche, autour de chaque point
local function stamp(grid: { number }, x: number, z: number, radius: number, reach: number)
	local r = radius + reach
	for i = math.max(0, (x - r + HALF_X) // CELL), math.min(NX - 1, (x + r + HALF_X) // CELL) do
		for j = math.max(0, (z - r + HALF_Z) // CELL), math.min(NZ - 1, (z + r + HALF_Z) // CELL) do
			local dx, dz = (i + 0.5) * CELL - HALF_X - x, (j + 0.5) * CELL - HALF_Z - z
			local d = math.sqrt(dx * dx + dz * dz) - radius
			local k = index(i, j)
			if d < grid[k] then
				grid[k] = d
			end
		end
	end
end

local function boxGap(x: number, z: number, cx: number, cz: number, hx: number, hz: number): number
	return math.max(math.abs(x - cx) - hx, math.abs(z - cz) - hz)
end

local ready = false
function Relief.prepare()
	if ready then
		return
	end
	ready = true
	roadGap, waterGap = table.create(NX * NZ, 99), table.create(NX * NZ, 99)
	for i = 1, #Config.Roads do
		for _, p in ipairs(Config.roadPath(i, 8)) do
			stamp(roadGap, p.X, p.Z, 0, 60)
		end
	end
	for i = 1, #WATERWAY - 1 do
		local a, b = WATERWAY[i], WATERWAY[i + 1]
		for step = 0, 12 do
			local t = step / 12
			-- les rives ondulent un peu
			local wave = math.noise(i + t, 3.7) * 5
			local wide = if a[3] > 60 or b[3] > 50 then (if (a[3] > b[3]) == (t == 0) and (t == 0 or t == 1) then a[3] + (b[3] - a[3]) * t else math.min(a[3], b[3])) else a[3] + (b[3] - a[3]) * t
			stamp(waterGap, a[1] + (b[1] - a[1]) * t + wave, a[2] + (b[2] - a[2]) * t, wide, 40)
		end
	end
	for i = 0, NX - 1 do
		local x = (i + 0.5) * CELL - HALF_X
		for j = 0, NZ - 1 do
			local z = (j + 0.5) * CELL - HALF_Z
			local k = index(i, j)
			local road, water = roadGap[k], waterGap[k]
			local city = boxGap(x, z, 0, 0, 280, 230)
			local flat = math.min(smooth(12, 58, road), smooth(4, 70, city), smooth(4, 40, water))
			for _, f in ipairs(FLAT) do
				flat = math.min(flat, smooth(0, f[5], boxGap(x, z, f[1], f[2], f[3], f[4])))
			end
			local h = flat * (15 * math.max(0, math.noise(x / 130, z / 130, 1.5) + 0.3) + 2.5 * math.noise(x / 38, z / 38, 7.5))
			local kind = if math.noise(x / 60, z / 60, 20.5) > 0.28 then M.LeafyGrass else M.Grass
			-- montagnes
			local rise = smooth(0.89, 1.13, Relief.edge(x, z) + math.noise(x / 90, z / 90, 4.5) * 0.05)
			if rise > 0 then
				local ridge = 1 - math.abs(math.noise(x / 120, z / 120, 9.5)) * 2
				h += rise * (70 + 95 * ridge + 26 * math.noise(x / 34, z / 34, 2.5)) + rise * 6 * math.noise(x / 13, z / 13, 6.5)
				if h > 98 + 22 * math.noise(x / 45, z / 45, 12.5) then
					kind = M.Snow
				elseif rise > 0.16 + 0.1 * math.noise(x / 25, z / 25, 15.5) then
					kind = M.Rock
				end
			end
			if road < 60 and rise < 0.02 then
				h = h * smooth(9, 40, road) - 0.35 * (1 - smooth(8, 12, road))
				if road < 9 then
					kind = M.Asphalt
				end
			end
			for _, f in ipairs(FIELDS) do
				if boxGap(x, z, f[1], f[2], f[3], f[4]) < 0 then
					kind = f[5]
				end
			end
			if water < 14 then -- berge de sable, puis le fond
				h = math.min(h, -9 + 9 * smooth(-12, 8, water))
				if water < 5 then
					kind = M.Sand
				end
			end
			if city < 0 then -- caché sous les sols de la ville
				h, kind = -0.5, M.Grass
			end
			heights[k], kinds[k] = h, kind
		end
	end
end

local function cellAt(x: number, z: number): number
	return index(math.clamp((x + HALF_X) // CELL, 0, NX - 1), math.clamp((z + HALF_Z) // CELL, 0, NZ - 1))
end
function Relief.height(x: number, z: number): number
	Relief.prepare()
	return heights[cellAt(x, z)]
end
function Relief.kind(x: number, z: number): Enum.Material
	Relief.prepare()
	return kinds[cellAt(x, z)]
end
-- Peut-on planter ici : de l'herbe, loin des routes, de l'eau et des quartiers
function Relief.free(x: number, z: number): boolean
	Relief.prepare()
	local k = cellAt(x, z)
	if roadGap[k] < 17 or waterGap[k] < 9 or boxGap(x, z, 0, 0, 286, 236) < 0 then
		return false
	end
	for _, f in ipairs(FLAT) do
		if boxGap(x, z, f[1], f[2], f[3], f[4]) < 4 then
			return false
		end
	end
	return kinds[k] == M.Grass or kinds[k] == M.LeafyGrass
end

-- Écrit le terrain par blocs, en laissant respirer le serveur entre deux
local CHUNK = 40
function Relief.build(terrain: Terrain)
	Relief.prepare()
	terrain.WaterColor = Color3.fromRGB(40, 120, 170)
	terrain.WaterTransparency = 0.5
	terrain.WaterReflectance = 0.6
	terrain.WaterWaveSize = 0.08
	terrain.WaterWaveSpeed = 8
	terrain:SetMaterialColor(M.Grass, Color3.fromRGB(104, 152, 74))
	terrain:SetMaterialColor(M.LeafyGrass, Color3.fromRGB(84, 132, 62))
	terrain:SetMaterialColor(M.Rock, Color3.fromRGB(104, 106, 114))
	terrain:SetMaterialColor(M.Snow, Color3.fromRGB(240, 246, 255))
	terrain:SetMaterialColor(M.Asphalt, Color3.fromRGB(66, 69, 80))
	terrain:SetMaterialColor(M.Sand, Color3.fromRGB(206, 188, 142))
	local count = 0
	for ci = 0, NX - 1, CHUNK do
		for cj = 0, NZ - 1, CHUNK do
			local ni, nj = math.min(CHUNK, NX - ci), math.min(CHUNK, NZ - cj)
			local low, high = math.huge, WATER
			for i = ci, ci + ni - 1 do
				for j = cj, cj + nj - 1 do
					local h = heights[index(i, j)]
					low, high = math.min(low, h), math.max(high, h)
				end
			end
			local y0 = (low - 16) // CELL * CELL
			local ny = math.ceil((high - y0) / CELL) + 1
			local materials, fill = table.create(ni), table.create(ni)
			for i = 1, ni do
				local mx, fx = table.create(ny), table.create(ny)
				for y = 1, ny do
					local base = y0 + (y - 1) * CELL
					local mz, fz = table.create(nj), table.create(nj)
					for j = 1, nj do
						local k = index(ci + i - 1, cj + j - 1)
						local solid = (heights[k] - base) / CELL
						if solid > 0 then
							mz[j], fz[j] = kinds[k], math.min(1, solid)
						elseif base < WATER and waterGap[k] < 14 then
							mz[j], fz[j] = M.Water, math.min(1, (WATER - base) / CELL)
						else
							mz[j], fz[j] = M.Air, 0
						end
					end
					mx[y], fx[y] = mz, fz
				end
				materials[i], fill[i] = mx, fx
			end
			local from = Vector3.new(ci * CELL - HALF_X, y0, cj * CELL - HALF_Z)
			terrain:WriteVoxels(Region3.new(from, from + Vector3.new(ni, ny, nj) * CELL), CELL, materials, fill)
			count += 1
			if count % 2 == 0 then
				task.wait()
			end
		end
	end
end

return Relief
