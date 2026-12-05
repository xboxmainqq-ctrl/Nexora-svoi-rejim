package ru.nexora.worldgen;

import cn.nukkit.level.format.generic.BaseFullChunk;
import cn.nukkit.level.generator.Normal;
import java.util.Map;
import java.util.logging.Logger;

/** Applies the deterministic NEXORA terrain model after native chunk generation. */
public final class NexoraGenerator extends Normal {
    private static final Logger LOG=Logger.getLogger("NEXORA-WorldGen");
    private static final int SEA=NexoraTerrain.SEA_LEVEL,GRID=18;
    private static final int B_BEDROCK=7,B_SAND=12,B_GRAVEL=13,B_SNOW=80,B_CLAY=82,B_SNOW_LAYER=78,B_ICE=79,
            B_PODZOL=243,B_TERRACOTTA=172;
    private NexoraTerrain terrain;
    private NexoraBiomes biomes;
    private long terrainSeed;
    private boolean rangeKnown;
    private int minY=0,maxY=255,failures;
    public NexoraGenerator(){super();}
    public NexoraGenerator(Map<String,Object> options){super(options);}
    @Override public String getName(){return "nexora";}

    @Override public void generateChunk(int chunkX,int chunkZ){
        super.generateChunk(chunkX,chunkZ);
        BaseFullChunk chunk=getChunkManager().getChunk(chunkX,chunkZ);
        if(chunk==null)return;
        try{shape(chunk,chunkX,chunkZ);}
        catch(RuntimeException exception){
            if(failures++<3)LOG.log(java.util.logging.Level.SEVERE,
                    "NEXORA terrain pass failed for chunk "+chunkX+","+chunkZ+"; vanilla terrain kept",exception);
        }
    }

    private void shape(BaseFullChunk chunk,int chunkX,int chunkZ){
        long seed=getChunkManager().getSeed();
        if(terrain==null||terrainSeed!=seed){terrain=new NexoraTerrain(seed);biomes=new NexoraBiomes(seed);terrainSeed=seed;}
        if(!rangeKnown)detectBuildRange(chunk);
        final NexoraTerrain t=terrain;final NexoraBiomes nb=biomes;final int lo=minY,hi=maxY,baseX=chunkX<<4,baseZ=chunkZ<<4;
        double[] heights=new double[GRID*GRID],rivers=new double[GRID*GRID],lakes=new double[GRID*GRID],mountains=new double[GRID*GRID],continents=new double[GRID*GRID],sample=new double[NexoraTerrain.OUT_COUNT];
        for(int gz=0;gz<GRID;gz++)for(int gx=0;gx<GRID;gx++){
            t.sample(baseX+gx-1,baseZ+gz-1,sample);
            heights[gz*GRID+gx]=sample[NexoraTerrain.OUT_HEIGHT];
            rivers[gz*GRID+gx]=sample[NexoraTerrain.OUT_RIVER];
            lakes[gz*GRID+gx]=sample[NexoraTerrain.OUT_LAKE];
            mountains[gz*GRID+gx]=sample[NexoraTerrain.OUT_MOUNTAIN];
            continents[gz*GRID+gx]=sample[NexoraTerrain.OUT_CONTINENT];
        }
        for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            int idx=(z+1)*GRID+(x+1);
            double slopeX=(heights[idx+1]-heights[idx-1])*0.5,slopeZ=(heights[idx+GRID]-heights[idx-GRID])*0.5;
            double slope=Math.sqrt(slopeX*slopeX+slopeZ*slopeZ);
            int target=(int)Math.round(heights[idx]);target=Math.max(lo+5,Math.min(hi-4,target));
            shapeColumn(chunk,t,nb,x,z,baseX+x,baseZ+z,target,slope,rivers[idx],lakes[idx],mountains[idx],continents[idx],lo,hi);
        }
    }

    private void shapeColumn(BaseFullChunk chunk,NexoraTerrain t,NexoraBiomes nb,int x,int z,int wx,int wz,
            int target,double slope,double river,double lake,double mountain,double continent,int lo,int hi){
        int surface=findSurface(chunk,x,z,lo,hi);
        int biome=nb.pick(wx,wz,target,river,lake,continent,mountain,slope);
        double climate=nb.temperature(wx,wz);
        if(chunk.getBlockId(x,lo,z)==AIR){
            int y=lo,limit=Math.min(hi,Math.max(surface,target));
            while(y<=limit&&chunk.getBlockId(x,y,z)==AIR){chunk.setBlockId(x,y,z,y==lo?B_BEDROCK:STONE);y++;}
        }
        if(target>surface){for(int y=Math.max(surface+1,lo);y<=target;y++)chunk.setBlockId(x,y,z,STONE);}
        else if(target<surface){for(int y=surface;y>target;y--)chunk.setBlockId(x,y,z,AIR);}
        int depth=SEA-target;double patch=t.patch(wx,wz);
        boolean desert=biome==NexoraBiomes.DESERT,mesa=biome==NexoraBiomes.MESA,
                beach=biome==NexoraBiomes.BEACH||biome==NexoraBiomes.COLD_BEACH;
        int top,filler,fillerDepth=3;
        if(target<SEA){
            if(depth<=6){top=B_SAND;filler=B_SAND;}
            else if(depth<=22){top=patch>0.12?B_GRAVEL:B_SAND;filler=top;}
            else{top=patch>0.20?B_CLAY:B_GRAVEL;filler=B_GRAVEL;fillerDepth=2;}
        }else if(beach){top=B_SAND;filler=B_SAND;}
        else if(target>=t.snowLine(wx,wz)+45.0*climate&&slope<1.6){top=B_SNOW;filler=STONE;fillerDepth=2;}
        else if(slope>=1.25||target>=215){top=STONE;filler=STONE;}
        else if(desert&&target<=125){top=B_SAND;filler=B_SAND;fillerDepth=4;}
        else if(mesa){top=B_SAND;filler=B_TERRACOTTA;fillerDepth=7;}
        else if(biome==NexoraBiomes.MEGA_TAIGA){top=B_PODZOL;filler=DIRT;}
        else if(target>=125&&patch>0.35){top=B_GRAVEL;filler=STONE;}
        else{top=GRASS;filler=DIRT;}
        if(mesa&&top==B_SAND)chunk.setBlock(x,target,z,B_SAND,1);   // red sand
        else chunk.setBlockId(x,target,z,top);
        for(int y=target-1;y>=Math.max(lo,target-fillerDepth);y--){
            int block=chunk.getBlockId(x,y,z);if(block!=AIR&&block!=STILL_WATER)chunk.setBlockId(x,y,z,filler);
        }
        if(target<SEA){
            for(int y=target+1;y<=SEA&&y<=hi;y++)chunk.setBlockId(x,y,z,STILL_WATER);
            if(NexoraBiomes.isFrozenBiome(biome)&&SEA<=hi)chunk.setBlockId(x,SEA,z,B_ICE);   // frozen surface
        }else if(top==GRASS&&NexoraBiomes.isColdLand(biome)&&target+1<=hi){
            chunk.setBlockId(x,target+1,z,B_SNOW_LAYER);                                       // snow cover
        }
        chunk.setBiomeId(x,z,biome);
    }
    private int findSurface(BaseFullChunk chunk,int x,int z,int lo,int hi){
        for(int y=hi;y>=lo;y--){int id=chunk.getBlockId(x,y,z);if(id!=AIR&&id!=STILL_WATER)return y;}
        return lo-1;
    }
    private void detectBuildRange(BaseFullChunk chunk){
        minY=canUse(chunk,-64)?-64:0;maxY=canUse(chunk,319)?319:255;rangeKnown=true;
        LOG.info("NEXORA terrain build range: Y "+minY+".."+maxY);
    }
    private static boolean canUse(BaseFullChunk chunk,int y){
        try{int original=chunk.getBlockId(0,y,0),probe=original==STONE?DIRT:STONE;
            chunk.setBlockId(0,y,0,probe);boolean ok=chunk.getBlockId(0,y,0)==probe;
            chunk.setBlockId(0,y,0,original);return ok;
        }catch(RuntimeException exception){return false;}
    }
}