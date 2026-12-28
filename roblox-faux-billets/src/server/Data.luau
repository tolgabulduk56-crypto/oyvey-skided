--!strict
-- Sauvegarde. Si le chargement échoue, on ne réécrit JAMAIS par-dessus l'ancienne partie.
local DataStoreService = game:GetService("DataStoreService")

local Data = {}
local RETRIES = 3

local store: DataStore? = nil
pcall(function()
	store = DataStoreService:GetDataStore("FauxBillets_v1")
end)

local function attempt(fn: () -> any): (boolean, any)
	local ok, result = false, nil
	for i = 1, RETRIES do
		ok, result = pcall(fn)
		if ok then
			return true, result
		end
		if i < RETRIES then
			task.wait(i)
		end
	end
	return false, result
end

-- Renvoie (chargement réussi, données ou nil)
function Data.load(userId: number): (boolean, any)
	local s = store
	if not s then
		return false, nil
	end
	return attempt(function()
		return (s:GetAsync("joueur_" .. userId))
	end)
end

function Data.save(userId: number, data: { [string]: any }): boolean
	local s = store
	if not s then
		return false
	end
	local ok, err = attempt(function()
		s:SetAsync("joueur_" .. userId, data)
		return true
	end)
	if not ok then
		warn("Sauvegarde impossible pour " .. userId .. " : " .. tostring(err))
	end
	return ok
end

return Data
