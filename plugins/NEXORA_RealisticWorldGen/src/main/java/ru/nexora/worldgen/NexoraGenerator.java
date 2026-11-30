package ru.nexora.worldgen;

import cn.nukkit.level.format.generic.BaseFullChunk;
import cn.nukkit.level.generator.Normal;
import java.util.Map;
import java.util.logging.Logger;

/** Applies deterministic NEXORA terrain and underground caves after native chunk generation. */
public final class NexoraGenerator extends Normal {
    private static final Logger LOG=Logger.getLogger("NEXORA-WorldGen");
    private static final int SEA=NexoraTerrain.SEA_LEVEL,GRID=18;
    private static final int B_BEDROCK=7,B_SAND=12,B_GRAVEL=13,B_SNOW=80,B_CLAY=82,\n            B_BROWN_MUSHROOM=39,B_RED_MUSHROOM=40,B_GLOWSTONE=89,B_MYCELIUM=110,B_QUARTZ=155;
    private static final int BIOME_OCEAN=0,BIOME_PLAINS=1,BIOME_DESERT=2,BIOME_HILLS=3,
            BIOME_FOREST=4,BIOME_RIVER=7,BIOME_LAKE=10,BIOME_BEACH=16,BIOME_DESERT_HILLS=17,BIOME_DEEP_OCEAN=24;
    private NexoraTerrain terrain;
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
        if(terrain==null||terrainSeed!=seed){terrain=new NexoraTerrain(seed);terrainSeed=seed;}
        if(!rangeKnown)detectBuildRange(chunk);
        final NexoraTerrain t=terrain;final int lo=minY,hi=maxY,baseX=chunkX<<4,baseZ=chunkZ<<4;
        double[] heights=new double[GRID*GRID],rivers=new double[GRID*GRID],lakes=new double[GRID*GRID],sample=new double[NexoraTerrain.OUT_COUNT];
        int[] surfaceHeights=new int[256];
        for(int gz=0;gz<GRID;gz++)for(int gx=0;gx<GRID;gx++){
            t.sample(baseX+gx-1,baseZ+gz-1,sample);
            heights[gz*GRID+gx]=sample[NexoraTerrain.OUT_HEIGHT];
            rivers[gz*GRID+gx]=sample[NexoraTerrain.OUT_RIVER];
            lakes[gz*GRID+gx]=sample[NexoraTerrain.OUT_LAKE];
        }
        for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            int idx=(z+1)*GRID+(x+1);
            double slopeX=(heights[idx+1]-heights[idx-1])*0.5,slopeZ=(heights[idx+GRID]-heights[idx-GRID])*0.5;
            double slope=Math.sqrt(slopeX*slopeX+slopeZ*slopeZ);
            int target=(int)Math.round(heights[idx]);target=Math.max(lo+5,Math.min(hi-4,target));
            surfaceHeights[z*16+x]=target;
            shapeColumn(chunk,t,x,z,baseX+x,baseZ+z,target,slope,rivers[idx],lakes[idx],lo,hi);
        }
        carveCaves(chunk,t,baseX,baseZ,surfaceHeights,lo);
        decorateCaves(chunk,baseX,baseZ,surfaceHeights,lo);
    }

    private void carveCaves(BaseFullChunk chunk,NexoraTerrain t,int baseX,int baseZ,int[] surfaceHeights,int lo){
        for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            int wx=baseX+x,wz=baseZ+z;
            int target=surfaceHeights[z*16+x];
            double dx=wx-64.0,dz=wz-64.0;
            if(dx*dx+dz*dz<110.0*110.0)continue;
            int bottom=Math.max(lo+8,12),top=target-6;
            for(int y=bottom;y<top;y++){
                if(!t.isCave(wx,y,wz))continue;
                int id=chunk.getBlockId(x,y,z);
                if(id==STONE||id==DIRT||id==GRASS||id==B_SAND||id==B_GRAVEL||id==B_CLAY){
                    chunk.setBlockId(x,y,z,(t.isUndergroundLake(wx,y,wz)||t.isUndergroundWaterfall(wx,y,wz))?STILL_WATER:AIR);
                }
            }
        }
    }

    /** Adds sparse, seed-stable stone formations only inside already-open cave air. */
    private void decorateCaves(BaseFullChunk chunk,int baseX,int baseZ,int[] surfaceHeights,int lo){
        for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            int wx=baseX+x,wz=baseZ+z,target=surfaceHeights[z*16+x];
            double dx=wx-64.0,dz=wz-64.0;
            if(dx*dx+dz*dz<110.0*110.0)continue;
            int bottom=Math.max(lo+9,13),top=target-7,floorFormationUntil=bottom-1;
            for(int y=bottom;y<top;y++){
                if(chunk.getBlockId(x,y,z)!=AIR)continue;
                int above=chunk.getBlockId(x,y+1,z),below=chunk.getBlockId(x,y-1,z);
                long ceilingHash=decorationHash(wx,y,wz,0x51A7L);
                long floorHash=decorationHash(wx,y,wz,0x7B31L);
                int caveBiome=terrainBiome(wx,y,wz);
                if(caveBiome==1&&below==STONE&&(floorHash&Long.MAX_VALUE)%1000L<95L){
                    chunk.setBlockId(x,y-1,z,B_MYCELIUM);
                    if((floorHash>>>9&0x7FFL)==17L)chunk.setBlockId(x,y,z,((floorHash>>>22)&1L)==0?B_BROWN_MUSHROOM:B_RED_MUSHROOM);
                }else if(caveBiome==2){
                    if(below==STONE&&(floorHash&Long.MAX_VALUE)%1000L<24L)
                        chunk.setBlockId(x,y-1,z,(floorHash&31L)==0?B_GLOWSTONE:B_QUARTZ);
                    else if(above==STONE&&(ceilingHash&Long.MAX_VALUE)%1000L<18L)
                        chunk.setBlockId(x,y+1,z,(ceilingHash&63L)==0?B_GLOWSTONE:B_QUARTZ);
                }
                int ceilingChance=caveBiome==3?24:13;
                int floorChance=caveBiome==3?20:10;
                if(above==STONE&&(ceilingHash&Long.MAX_VALUE)%1000L<ceilingChance){
                    int length=1+(int)((ceilingHash>>>12)% (caveBiome==3?4L:3L));
                    for(int n=0;n<length&&y-n>=bottom;n++){
                        if(chunk.getBlockId(x,y-n,z)!=AIR)break;
                        chunk.setBlockId(x,y-n,z,STONE);
                    }
                }else if(below==STONE&&y>floorFormationUntil
                        &&(floorHash&Long.MAX_VALUE)%1000L<floorChance){
                    int length=1+(int)((floorHash>>>12)% (caveBiome==3?4L:3L));
                    for(int n=0;n<length&&y+n<top;n++){
                        if(chunk.getBlockId(x,y+n,z)!=AIR)break;
                        chunk.setBlockId(x,y+n,z,STONE);
                    }
                    floorFormationUntil=y+length-1;
                }
            }
        }
    }

    private int terrainBiome(int x,int y,int z){return terrain.undergroundBiome(x,y,z);}\n\n    /** Coordinate hash keeps cave decorations identical across chunk borders and reloads. */
    private static long decorationHash(int x,int y,int z,long salt){
        long h=salt+x*0x9E3779B97F4A7C15L+y*0xC2B2AE3D27D4EB4FL+z*0x165667B19E3779F9L;
        h=(h^(h>>>30))*0xBF58476D1CE4E5B9L;
        h=(h^(h>>>27))*0x94D049BB133111EBL;
        return h^(h>>>31);
    }

    private void shapeColumn(BaseFullChunk chunk,NexoraTerrain t,int x,int z,int wx,int wz,
            int target,double slope,double river,double lake,int lo,int hi){
        int surface=findSurface(chunk,x,z,lo,hi),oldBiome=chunk.getBiomeId(x,z);
        if(chunk.getBlockId(x,lo,z)==AIR){
            int y=lo,limit=Math.min(hi,Math.max(surface,target));
            while(y<=limit&&chunk.getBlockId(x,y,z)==AIR){chunk.setBlockId(x,y,z,y==lo?B_BEDROCK:STONE);y++;}
        }
        if(target>surface){for(int y=Math.max(surface+1,lo);y<=target;y++)chunk.setBlockId(x,y,z,STONE);}
        else if(target<surface){for(int y=surface;y>target;y--)chunk.setBlockId(x,y,z,AIR);}
        int depth=SEA-target;double patch=t.patch(wx,wz),climate=t.climate(wx,wz);
        boolean inlandLake=target>SEA&&target<SEA+4&&lake>0.68;
        boolean desert=oldBiome==BIOME_DESERT||oldBiome==BIOME_DESERT_HILLS,beach=false;
        boolean dryRegion=climate>0.34&&target>SEA+3&&target<155;
        boolean badlands=climate>0.58&&target>SEA+15&&slope<1.8;
        int top,filler,fillerDepth=3;
        if(target<SEA){
            if(depth<=6){top=B_SAND;filler=B_SAND;}
            else if(depth<=22){top=patch>0.12?B_GRAVEL:B_SAND;filler=top;}
            else{top=patch>0.20?B_CLAY:B_GRAVEL;filler=B_GRAVEL;fillerDepth=2;}
        }else if(target<=SEA+2&&slope<1.4){top=B_SAND;filler=B_SAND;beach=true;}
        else if(target>=t.snowLine(wx,wz)&&slope<1.6){top=B_SNOW;filler=STONE;fillerDepth=2;}
        else if(badlands){top=172;filler=172;fillerDepth=5;}
        else if(dryRegion){top=B_SAND;filler=24;fillerDepth=5;}
        else if(slope>=1.25||target>=215){top=STONE;filler=STONE;}
        else if(desert&&target<=110){top=B_SAND;filler=B_SAND;fillerDepth=4;}
        else if(target>=125&&patch>0.35){top=B_GRAVEL;filler=STONE;}
        else{top=GRASS;filler=DIRT;}
        chunk.setBlockId(x,target,z,top);
        for(int y=target-1;y>=Math.max(lo,target-fillerDepth);y--){
            int block=chunk.getBlockId(x,y,z);if(block!=AIR&&block!=STILL_WATER)chunk.setBlockId(x,y,z,filler);
        }
        if(target<SEA)for(int y=target+1;y<=SEA&&y<=hi;y++)chunk.setBlockId(x,y,z,STILL_WATER);
        else if(inlandLake){for(int y=target+1;y<=SEA+2&&y<=hi;y++)chunk.setBlockId(x,y,z,STILL_WATER);}
        int biome=oldBiome;
        if(target<SEA){biome=depth>=24?BIOME_DEEP_OCEAN:BIOME_OCEAN;if((river>0.5&&depth<=8)||lake>0.62)biome=BIOME_RIVER;}
        else if(inlandLake)biome=BIOME_LAKE;
        else{
            if(isWaterBiome(oldBiome))biome=patch>0.15?BIOME_FOREST:BIOME_PLAINS;
            if(dryRegion||badlands)biome=BIOME_DESERT;
            if(beach)biome=BIOME_BEACH;else if(target>=140)biome=BIOME_HILLS;
        }
        if(biome!=oldBiome)chunk.setBiomeId(x,z,biome);
    }
    private int findSurface(BaseFullChunk chunk,int x,int z,int lo,int hi){
        for(int y=hi;y>=lo;y--){int id=chunk.getBlockId(x,y,z);if(id!=AIR&&id!=STILL_WATER)return y;}
        return lo-1;
    }
    private static boolean isWaterBiome(int id){
        return id==BIOME_OCEAN||id==BIOME_RIVER||id==10||id==11||id==BIOME_DEEP_OCEAN||(id>=40&&id<=47);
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