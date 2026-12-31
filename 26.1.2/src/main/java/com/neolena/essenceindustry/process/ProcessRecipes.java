package com.neolena.essenceindustry.process;

import java.util.*;
import java.util.function.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.crafting.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

/** Native recipe registration and generation-scoped machine catalogue; no AE types are referenced. */
public final class ProcessRecipes {
    private static final org.slf4j.Logger LOGGER=com.mojang.logging.LogUtils.getLogger();
    private static final DeferredRegister<RecipeType<?>> TYPES=DeferredRegister.create(Registries.RECIPE_TYPE,"essenceindustry");
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS=DeferredRegister.create(Registries.RECIPE_SERIALIZER,"essenceindustry");
    public static final DeferredHolder<RecipeType<?>,RecipeType<NativeProcessRecipe>> TYPE=TYPES.register("process",()->new RecipeType<>(){public String toString(){return "essenceindustry:process";}});
    public static final DeferredHolder<RecipeSerializer<?>,RecipeSerializer<NativeProcessRecipe>> SERIALIZER=SERIALIZERS.register("process",()->new RecipeSerializer<>(NativeProcessRecipe.MAP_CODEC,ByteBufCodecs.fromCodecWithRegistries(NativeProcessRecipe.MAP_CODEC.codec())));
    private record Entry(String id,NativeProcessRecipe recipe){}
    private record Index(Collection<RecipeHolder<?>> source,long generation,Map<String,List<Entry>> machines,Set<String> rejected){}
    private static final Map<MinecraftServer,Index> INDEX=new WeakHashMap<>();
    public static void register(IEventBus bus){
        TYPES.register(bus);SERIALIZERS.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.OnDatapackSyncEvent e)->e.sendRecipes(TYPE.get()));
    }
    private static synchronized Index index(ServerLevel level){
        var server=level.getServer();var recipes=server.getRecipeManager().getRecipes();var previous=INDEX.get(server);
        if(previous!=null&&previous.source()==recipes)return previous;
        var machines=new HashMap<String,List<Entry>>();
        for(var holder:recipes)if(holder.value() instanceof NativeProcessRecipe recipe)
            machines.computeIfAbsent(recipe.machine(),k->new ArrayList<>()).add(new Entry(holder.id().identifier().toString(),recipe));
        machines.replaceAll((k,v)->v.stream().sorted(Comparator.comparing(Entry::id)).toList());
        var next=new Index(recipes,previous==null?1:Math.addExact(previous.generation(),1),Map.copyOf(machines),new HashSet<>());INDEX.put(server,next);return next;
    }
    public static long generation(ServerLevel level){return index(level).generation();}
    /** Immutable definitions from the same reload-generation index used by standalone machines. */
    public static Map<String,NativeProcessRecipe> catalog(ServerLevel level,String machine){
        var result=new LinkedHashMap<String,NativeProcessRecipe>();
        for(var entry:index(level).machines().getOrDefault(machine,List.of()))result.put(entry.id(),entry.recipe());
        return Collections.unmodifiableMap(result);
    }

    public static Optional<ProcessPlan<ProcessResource>> find(ServerLevel level,String machine,Map<ProcessResource,Long> available,Set<String> requirements,RandomSource random){
        return find(level,machine,available,requirements,random,outputs->true,payment->true);
    }
    public static Optional<ProcessPlan<ProcessResource>> find(ServerLevel level,String machine,Map<ProcessResource,Long> available,Set<String> requirements,RandomSource random,Predicate<Map<ProcessResource,Long>> outputSpace){
        return find(level,machine,available,requirements,random,outputSpace,payment->true);
    }
    public static Optional<ProcessPlan<ProcessResource>> find(ServerLevel level,String machine,Map<ProcessResource,Long> available,Set<String> requirements,RandomSource random,Predicate<Map<ProcessResource,Long>> outputSpace,LongPredicate firstPaymentAvailable){
        return find(level,machine,available,requirements,Map.of(),random,outputSpace,firstPaymentAvailable);
    }
    /** Admission must preflight worst-case output capacity before consuming any random outcomes. */
    public static Optional<ProcessPlan<ProcessResource>> find(ServerLevel level,String machine,Map<ProcessResource,Long> available,Set<String> requirements,Map<String,Long> environment,RandomSource random,Predicate<Map<ProcessResource,Long>> outputSpace,LongPredicate firstPaymentAvailable){
        var index=index(level);
        for(var entry:index.machines().getOrDefault(machine,List.of())){
            if(index.rejected().contains(entry.id()))continue;
            var recipe=entry.recipe();
            Map<ProcessResource,Long> maximum;
            try { maximum=recipe.maximumOutputs(); }
            catch(RuntimeException e){reject(index,entry,e);continue;}
            // Host admission failures are not recipe failures; do not swallow host exceptions.
            if(!outputSpace.test(maximum)||!firstPaymentAvailable.test(BatchClock.due(new BatchClock.Definition(recipe.duration(),recipe.energy()),1)))continue;
            try {
                var plan=recipe.resolve(entry.id(),index.generation(),available,requirements,environment,random);
                if(plan.isPresent())return plan;
            } catch(RuntimeException e){reject(index,entry,e);}
        }
        return Optional.empty();
    }
    private static void reject(Index index,Entry entry,RuntimeException error){
        if(index.rejected().add(entry.id()))LOGGER.warn("Ignoring invalid process recipe {} in generation {}: {}",entry.id(),index.generation(),error.toString());
    }
    private ProcessRecipes(){}
}
