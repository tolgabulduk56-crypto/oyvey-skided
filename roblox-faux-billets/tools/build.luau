-- Assemble les scripts en un fichier Roblox Studio. Usage : lune run tools/build
local fs = require("@lune/fs")
local luau = require("@lune/luau")
local roblox = require("@lune/roblox")
local Instance = roblox.Instance

local game = Instance.new("DataModel")
local function script(class: string, name: string, path: string, parent: any)
	local source = fs.readFile(path)
	luau.compile(source) -- s'arrête ici en cas d'erreur de syntaxe
	local s = Instance.new(class)
	s.Name = name
	s.Source = source
	s.Parent = parent
end

local workspace = game:GetService("Workspace")
workspace.StreamingEnabled = false
workspace.FallenPartsDestroyHeight = -500
local lighting = game:GetService("Lighting")
-- ces réglages ne peuvent pas être changés par un script en jeu
lighting.Technology = roblox.Enum.Technology.Future
lighting.LightingStyle = roblox.Enum.LightingStyle.Realistic
lighting.PrioritizeLightingQuality = false -- sur un appareil lent, garder la fluidité d'abord
game:GetService("SoundService")

local shared = Instance.new("Folder")
shared.Name = "Shared"
shared.Parent = game:GetService("ReplicatedStorage")
script("ModuleScript", "Config", "src/shared/Config.luau", shared)
script("ModuleScript", "BillArt", "src/shared/BillArt.luau", shared)
script("ModuleScript", "Magasin", "src/shared/Magasin.luau", shared)

local server = game:GetService("ServerScriptService")
script("ModuleScript", "Relief", "src/server/Relief.luau", server)
script("ModuleScript", "World", "src/server/World.luau", server)
script("ModuleScript", "Codes", "src/server/Codes.luau", server)
script("ModuleScript", "Data", "src/server/Data.luau", server)
script("Script", "Main", "src/server/Main.server.luau", server)

local starter = game:GetService("StarterPlayer")
local scripts = Instance.new("StarterPlayerScripts")
scripts.Name = "StarterPlayerScripts"
scripts.Parent = starter
script("LocalScript", "Main", "src/client/Main.client.luau", scripts)

fs.writeFile("FauxBillets.rbxl", roblox.serializePlace(game))
print("OK : FauxBillets.rbxl")
