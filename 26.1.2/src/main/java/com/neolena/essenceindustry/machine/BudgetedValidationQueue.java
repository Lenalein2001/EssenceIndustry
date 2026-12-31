package com.neolena.essenceindustry.machine;
import java.util.*;
import java.util.function.*;
/** Single-threaded cooperative work. Budget counts reported units, not elapsed CPU time. */
public final class BudgetedValidationQueue<K> {
 public record Progress(int used,boolean complete){public Progress{if(used<0)throw new IllegalArgumentException("Negative work");}}
 public interface Task {
  /** Inspect at most allowance work units; stage results without publishing them. */
  Progress step(int allowance);
  /** Publish staged results only while this request remains current and valid. */
  default void complete(){}
  /** Release host pending state after a current task fails; hosts should back off retries. */
  default void failed(RuntimeException failure){}
 }
 private record Entry(Task task,BooleanSupplier valid){}
 private final LinkedHashMap<K,Entry> pending=new LinkedHashMap<>();
 private final BiConsumer<K,RuntimeException> failures;
 private boolean draining;
 public BudgetedValidationQueue(BiConsumer<K,RuntimeException> failures){this.failures=Objects.requireNonNull(failures);}
 /** Every replacement is a new revision, even during an executing task. */
 public void request(K key,Task task,BooleanSupplier valid){pending.put(Objects.requireNonNull(key),new Entry(Objects.requireNonNull(task),Objects.requireNonNull(valid)));}
 public void cancel(K key){pending.remove(key);}
 private void removeCurrent(K key,Entry entry){if(pending.get(key)==entry)pending.remove(key);}
 public void clear(){pending.clear();}
 public int size(){return pending.size();}
 /** Each task present at entry gets at most one slice; new requests wait for next drain. */
 public int drain(int budget,int quantum){
  if(budget<0||quantum<1)throw new IllegalArgumentException("Invalid budget");
  if(draining||budget==0)return 0;
  draining=true;int used=0;
  // Copy immutable entries: live Map.Entry nodes would expose replacements during a callback.
  var visits=pending.entrySet().stream().map(e->Map.entry(e.getKey(),e.getValue())).toList();
  try{for(var visit:visits){
   if(used>=budget)break;
   var key=visit.getKey();var entry=visit.getValue();
   if(pending.get(key)!=entry)continue;
   try{
    if(!entry.valid().getAsBoolean()){removeCurrent(key,entry);continue;}
    if(pending.get(key)!=entry)continue;
    int allowance=Math.min(quantum,budget-used);
    var result=Objects.requireNonNull(entry.task().step(allowance));
    if(result.used()>allowance)throw new IllegalArgumentException("Task exceeded allowance");
    used+=result.used();
    if(pending.get(key)!=entry)continue;
    if(!entry.valid().getAsBoolean()){removeCurrent(key,entry);continue;}
    if(pending.get(key)!=entry)continue;
    if(result.complete()){entry.task().complete();removeCurrent(key,entry);}
    else {removeCurrent(key,entry);pending.put(key,entry);}
   }catch(RuntimeException error){
    if(pending.get(key)==entry){
     removeCurrent(key,entry);
     try{entry.task().failed(error);}catch(RuntimeException callbackError){if(callbackError!=error)error.addSuppressed(callbackError);}
    }
    try{failures.accept(key,error);}catch(RuntimeException diagnosticError){if(diagnosticError!=error)error.addSuppressed(diagnosticError);}
   }
  }}finally{draining=false;}
  return used;
 }
}
