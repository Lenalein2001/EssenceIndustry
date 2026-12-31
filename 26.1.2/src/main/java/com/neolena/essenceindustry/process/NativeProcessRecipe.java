package com.neolena.essenceindustry.process;

import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** Data-pack recipe. Resolution uses a capacitated matching graph, including retained catalysts. */
public record NativeProcessRecipe(int version, String machine, int duration, long energy,
        List<Demand> inputs, List<Demand> catalysts, List<Yield> outputs,
        Set<String> requirements, Map<String,Long> minimumRequirements) implements Recipe<NativeProcessRecipe.Input> {
    public record Demand(Optional<ProcessResource> exact, Optional<Identifier> itemTag,
            Optional<Identifier> fluidTag, long amount) {
        public static final Codec<Demand> CODEC = ProcessCodecSafety.safe(RecordCodecBuilder.create(i -> i.group(
                ProcessResource.CODEC.optionalFieldOf("exact").forGetter(Demand::exact),
                Identifier.CODEC.optionalFieldOf("item_tag").forGetter(Demand::itemTag),
                Identifier.CODEC.optionalFieldOf("fluid_tag").forGetter(Demand::fluidTag),
                ProcessCodecs.POSITIVE.fieldOf("amount").forGetter(Demand::amount)).apply(i,Demand::new)));
        public Demand {
            if ((exact.isPresent()?1:0)+(itemTag.isPresent()?1:0)+(fluidTag.isPresent()?1:0)!=1 || amount<1)
                throw new IllegalArgumentException("Demand needs exactly one selector and positive quantity");
        }
        public boolean matches(ProcessResource key) {
            return exact.map(expected -> expected.isItem()==key.isItem() && (key.isItem()?expected.item().equals(key.item()):expected.fluid().equals(key.fluid()))).orElseGet(() -> key.isItem()
                    ? itemTag.map(id -> key.item().typeHolder().is(TagKey.create(Registries.ITEM,id))).orElse(false)
                    : fluidTag.map(id -> key.fluid().typeHolder().is(TagKey.create(Registries.FLUID,id))).orElse(false));
        }
    }
    public record Yield(ProcessResource resource, long amount, double chance) {
        public static final Codec<Yield> CODEC = ProcessCodecSafety.safe(RecordCodecBuilder.create(i -> i.group(
                ProcessResource.CODEC.fieldOf("resource").forGetter(Yield::resource),
                ProcessCodecs.POSITIVE.fieldOf("amount").forGetter(Yield::amount),
                Codec.doubleRange(0,1).optionalFieldOf("chance",1D).forGetter(Yield::chance)).apply(i,Yield::new)));
        public Yield { if (resource==null || amount<1 || !Double.isFinite(chance) || chance<0 || chance>1) throw new IllegalArgumentException("Invalid output"); }
    }
    public static final MapCodec<NativeProcessRecipe> MAP_CODEC = ProcessCodecSafety.safeMap(RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.intRange(1,1).optionalFieldOf("version",1).forGetter(NativeProcessRecipe::version),
            Identifier.CODEC.xmap(Identifier::toString,Identifier::parse).fieldOf("machine").forGetter(NativeProcessRecipe::machine),
            Codec.intRange(1,Integer.MAX_VALUE).fieldOf("duration").forGetter(NativeProcessRecipe::duration),
            ProcessCodecs.NONNEGATIVE.fieldOf("energy").forGetter(NativeProcessRecipe::energy),
            Demand.CODEC.listOf(0,64).fieldOf("inputs").forGetter(NativeProcessRecipe::inputs),
            Demand.CODEC.listOf(0,64).optionalFieldOf("catalysts",List.of()).forGetter(NativeProcessRecipe::catalysts),
            Yield.CODEC.listOf(1,64).fieldOf("outputs").forGetter(NativeProcessRecipe::outputs),
            ProcessCodecs.REQUIREMENTS.optionalFieldOf("requirements",Set.of()).forGetter(NativeProcessRecipe::requirements),
            Codec.unboundedMap(Codec.STRING,ProcessCodecs.NONNEGATIVE).optionalFieldOf("minimum_requirements",Map.of()).forGetter(NativeProcessRecipe::minimumRequirements)
    ).apply(i,NativeProcessRecipe::new)));
    public NativeProcessRecipe {
        if (version!=1 || duration<1 || energy<0 || machine==null) throw new IllegalArgumentException("Invalid recipe");
        Identifier.parse(machine);
        inputs=List.copyOf(inputs); catalysts=List.copyOf(catalysts); outputs=List.copyOf(outputs);
        requirements=Set.copyOf(requirements);minimumRequirements=Map.copyOf(minimumRequirements);
        if(inputs.size()>64||catalysts.size()>64||outputs.isEmpty()||outputs.size()>64||requirements.size()>64||minimumRequirements.size()>64)
            throw new IllegalArgumentException("Recipe exceeds bounded recipe size");
        ProcessRequirements.encode(requirements,minimumRequirements);
        var totals = new HashMap<ProcessResource,Long>();
        for(var out:outputs) if(out.chance()>0) totals.merge(out.resource(),out.amount(),Math::addExact);
    }
    public Map<ProcessResource,Long> maximumOutputs() {
        var result = new HashMap<ProcessResource,Long>();
        for(var out:outputs) if(out.chance()>0) result.merge(out.resource().canonical(),out.amount(),Math::addExact);
        return Map.copyOf(result);
    }
    public Optional<ProcessPlan<ProcessResource>> resolve(String recipeId,long generation,
            Map<ProcessResource,Long> available,Set<String> flags,RandomSource random) {
        return resolve(recipeId,generation,available,flags,Map.of(),random);
    }
    public Optional<ProcessPlan<ProcessResource>> resolve(String recipeId,long generation,
            Map<ProcessResource,Long> available,Set<String> flags,Map<String,Long> environment,RandomSource random) {
        var required=ProcessRequirements.encode(requirements,minimumRequirements);
        if(!ProcessRequirements.satisfied(required,flags,environment).containsAll(required))return Optional.empty();
        var allocation=allocate(available);
        if(allocation==null)return Optional.empty();
        var produced=new HashMap<ProcessResource,Long>();
        for(var out:outputs) if(out.chance()>=1 || out.chance()>0 && random.nextDouble()<out.chance())
            produced.merge(out.resource().canonical(),out.amount(),Math::addExact);
        return Optional.of(new ProcessPlan<>(1,recipeId,generation,new BatchClock.Definition(duration,energy),
                allocation.get(0),allocation.get(1),produced,required));
    }
    private List<Map<ProcessResource,Long>> allocate(Map<ProcessResource,Long> available) {
        if(available.size()>256)throw new IllegalArgumentException("Too many resource variants");
        for(var n:available.values())if(n<0)throw new IllegalArgumentException("Negative resource quantity");
        var resources=new ArrayList<>(available.keySet());
        var demands=new ArrayList<>(inputs);demands.addAll(catalysts);
        int source=0,resourceBase=1,demandBase=resourceBase+resources.size(),sink=demandBase+demands.size(),size=sink+1;
        long[][] residual=new long[size][size];
        for(int r=0;r<resources.size();r++)residual[source][resourceBase+r]=available.get(resources.get(r));
        for(int d=0;d<demands.size();d++) {
            residual[demandBase+d][sink]=demands.get(d).amount();
            for(int r=0;r<resources.size();r++)if(demands.get(d).matches(resources.get(r)))
                residual[resourceBase+r][demandBase+d]=demands.get(d).amount();
        }
        while(true) {
            int[] parent=new int[size];Arrays.fill(parent,-1);parent[source]=source;
            var queue=new ArrayDeque<Integer>();queue.add(source);
            while(!queue.isEmpty()&&parent[sink]<0) {
                int node=queue.remove();for(int next=0;next<size;next++)if(parent[next]<0&&residual[node][next]>0){parent[next]=node;queue.add(next);}
            }
            if(parent[sink]<0)break;
            long flow=Long.MAX_VALUE;for(int n=sink;n!=source;n=parent[n])flow=Math.min(flow,residual[parent[n]][n]);
            for(int n=sink;n!=source;n=parent[n]){residual[parent[n]][n]-=flow;residual[n][parent[n]]=Math.addExact(residual[n][parent[n]],flow);}
        }
        for(int d=0;d<demands.size();d++)if(residual[demandBase+d][sink]!=0)return null;
        var consumed=new HashMap<ProcessResource,Long>();var retained=new HashMap<ProcessResource,Long>();
        for(int d=0;d<demands.size();d++)for(int r=0;r<resources.size();r++){
            long n=residual[demandBase+d][resourceBase+r];
            if(n>0)(d<inputs.size()?consumed:retained).merge(resources.get(r),n,Math::addExact);
        }
        return List.of(Map.copyOf(consumed),Map.copyOf(retained));
    }
    public record Input(Map<ProcessResource,Long> available,Set<String> requirements,Map<String,Long> environment) implements RecipeInput {
        public Input { available=Map.copyOf(available);requirements=Set.copyOf(requirements);environment=Map.copyOf(environment); }
        public int size(){return 0;}
        public ItemStack getItem(int index){throw new IndexOutOfBoundsException(index);}
        @Override public boolean isEmpty(){return available.isEmpty();}
    }
    @Override public boolean matches(Input input,Level level){var required=ProcessRequirements.encode(requirements,minimumRequirements);return ProcessRequirements.satisfied(required,input.requirements(),input.environment()).containsAll(required)&&allocate(input.available())!=null;}
    @Override public ItemStack assemble(Input input){return ItemStack.EMPTY;}
    @Override public boolean isSpecial(){return true;}
    @Override public boolean showNotification(){return false;}
    @Override public String group(){return machine;}
    @Override public RecipeSerializer<NativeProcessRecipe> getSerializer(){return ProcessRecipes.SERIALIZER.get();}
    @Override public RecipeType<NativeProcessRecipe> getType(){return ProcessRecipes.TYPE.get();}
    @Override public PlacementInfo placementInfo(){return PlacementInfo.NOT_PLACEABLE;}
    @Override public RecipeBookCategory recipeBookCategory(){return RecipeBookCategories.CRAFTING_MISC;}
}
