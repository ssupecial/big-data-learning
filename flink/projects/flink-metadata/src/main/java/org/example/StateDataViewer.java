package org.example;

import org.apache.flink.api.common.RuntimeExecutionMode;
import org.apache.flink.api.common.state.ValueState;
import org.apache.flink.api.common.state.ValueStateDescriptor;
import org.apache.flink.api.common.typeinfo.Types;
import org.apache.flink.state.api.OperatorIdentifier;
import org.apache.flink.state.api.SavepointReader;
import org.apache.flink.state.api.functions.KeyedStateReaderFunction;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.runtime.state.StateBackend;
import org.apache.flink.runtime.state.hashmap.HashMapStateBackend;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.util.Collector;
import org.apache.flink.api.java.tuple.Tuple2;

public class StateDataViewer {

    // (1) KeyedStateReaderFunction: 각 key에 대해 state를 읽어서 출력 레코드를 만든다
    public static class RunningSumReader extends KeyedStateReaderFunction<Long, Tuple2<Long, Long>> {
        private transient ValueState<Long> sumState;

        @Override
        public void open(Configuration parameters) throws Exception {
            // [중요] 원본 코드와 "이름"과 "타입"이 100% 일치해야 함
            ValueStateDescriptor<Long> desc =
                    new ValueStateDescriptor<>("running-sum", Types.LONG);
            sumState = getRuntimeContext().getState(desc);
        }

        @Override
        public void readKey(Long key, Context ctx, Collector<Tuple2<Long, Long>> out) throws Exception {
            // 상태 값을 읽어서 (Key, Value) 튜플로 출력
            Long sum = sumState.value();
            out.collect(Tuple2.of(key, sum));
        }
    }

    public static void main(String[] args) throws Exception {
        // (2) DataStream API를 BATCH 실행 모드로
        StreamExecutionEnvironment env = StreamExecutionEnvironment.getExecutionEnvironment();
        env.setRuntimeMode(RuntimeExecutionMode.BATCH);

        // (3) 체크포인트/세이브포인트 경로 지정 (예: file:///tmp/flink-checkpoints/.../chk-8)
        String CHECKPOINT_PATH ="/tmp/flink-checkpoints/02555af418cd982c64eb84dbe3505606/chk-6";

        // (4) 원래 잡이 사용한 StateBackend와 동일해야 함
        //     별도 지정이 없으므로(로컬 기본) HashMapStateBackend로 설정
        StateBackend backend = new HashMapStateBackend();

        SavepointReader reader = SavepointReader.read(env, CHECKPOINT_PATH, backend);

        // (5) operator 식별은 UID로
        DataStream<Tuple2<Long, Long>> sums =
                reader.readKeyedState(
                        OperatorIdentifier.forUid("sum-operator-uid"),
                        // OperatorIdentifier.forUidHash("91f194c2327804132a6f56c8f2ead089"), // _metadata에서 operator ID 해시로도 가능 (단, forUidHash 함수 사용)
                        new RunningSumReader(),
                        Types.LONG,                         // Key type
                        Types.TUPLE(Types.LONG, Types.LONG) // Output type (key, sum)
                );

        sums.print();

        env.execute("StateDataViewer");
    }
}
