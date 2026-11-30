"""Academic broker probe; launch via the Compose-label-guarded PowerShell wrapper."""
import os
import time
import uuid
from datetime import datetime, timezone

import pika


def require(condition, detail):
    if not condition:
        raise RuntimeError(detail)


def run(ch):
    run_id = 'p360.5b13l.' + uuid.uuid4().hex
    source, main, dlx, dlq = (run_id + '.' + suffix for suffix in ('x', 'q', 'dlx', 'dlq'))
    print(f'utc={datetime.now(timezone.utc).isoformat()} vhost=/academico prefix={run_id}', flush=True)
    for exchange in (source, dlx):
        ch.exchange_declare(exchange, exchange_type='direct')
    ch.queue_declare(dlq)
    ch.queue_bind(dlq, dlx, 'dead')
    ch.queue_declare(main, arguments={'x-dead-letter-exchange': dlx, 'x-dead-letter-routing-key': 'dead'})
    ch.queue_bind(main, source, 'test')
    ch.confirm_delivery()

    def publish(case):
        msgid = run_id + '.' + case
        ch.basic_publish(source, 'test', case.encode(), pika.BasicProperties(message_id=msgid), mandatory=True)
        return msgid

    def get(queue, msgid, case):
        deadline = time.monotonic() + 5
        while time.monotonic() < deadline:
            method, props, body = ch.basic_get(queue, auto_ack=False)
            if method is not None:
                require(props.message_id == msgid and body == case.encode(), f'Unexpected message in {queue}')
                return method, props
            time.sleep(0.05)
        raise RuntimeError(f'No {case} in {queue}')

    def empty(queue):
        require(ch.basic_get(queue, auto_ack=False)[0] is None, f'Unexpected delivery in {queue}')

    message = publish('ack')
    method, _ = get(main, message, 'ack')
    require(not method.redelivered, 'First ACK delivery flagged as redelivery')
    ch.basic_ack(method.delivery_tag)
    empty(main)
    empty(dlq)
    print('PASS ACK: source and DLQ empty after ACK')

    message = publish('requeue')
    method, _ = get(main, message, 'requeue')
    require(not method.redelivered, 'First requeue delivery flagged as redelivery')
    ch.basic_nack(method.delivery_tag, requeue=True)
    method, props = get(main, message, 'requeue')
    require(method.redelivered and 'x-death' not in (props.headers or {}), 'Expected redelivery without x-death')
    ch.basic_ack(method.delivery_tag)
    empty(main)
    empty(dlq)
    print('PASS NACK requeue=true: same ID, redelivered=true, no x-death; then ACK')

    message = publish('dead')
    method, _ = get(main, message, 'dead')
    ch.basic_nack(method.delivery_tag, requeue=False)
    method, props = get(dlq, message, 'dead')
    deaths = (props.headers or {}).get('x-death', [])
    require(method.exchange == dlx and method.routing_key == 'dead', 'Unexpected dead-letter route')
    require(len(deaths) == 1, f'Unexpected x-death: {deaths!r}')
    death = deaths[0]
    require(death['reason'] == 'rejected' and death['queue'] == main and death['count'] == 1
            and death['exchange'] == source and death['routing-keys'] == ['test'], 'Invalid x-death metadata')
    ch.basic_ack(method.delivery_tag)
    empty(main)
    empty(dlq)
    print(f'PASS NACK requeue=false: same ID in DLQ, x-death reason=rejected count=1 queue={main}')
    topic = run_id + '.topic'
    ch.exchange_declare(topic, exchange_type='topic')
    ch.queue_bind(main, topic, 'demo.*')
    message = run_id + '.topic-message'
    props = pika.BasicProperties(message_id=message)
    ch.basic_publish(topic, 'demo.ok', b'topic', props, mandatory=True)
    method, _ = get(main, message, 'topic')
    ch.basic_ack(method.delivery_tag)
    empty(main)
    try:
        ch.basic_publish(topic, 'unbound.key', b'unrouted', mandatory=True)
    except pika.exceptions.UnroutableError:
        print('PASS mandatory unroutable: returned to publisher')
    else:
        raise RuntimeError('Expected unroutable return')
    try:
        ch.basic_publish(run_id + '.missing', 'test', b'missing', mandatory=True)
    except pika.exceptions.ChannelClosedByBroker as exc:
        require(exc.reply_code == 404, 'Expected broker NOT_FOUND')
        print('PASS nonexistent exchange: broker closed test channel with 404')
    else:
        raise RuntimeError('Expected exchange NOT_FOUND')
    print('PASS topic delivery and ACK; topology retained (no delete/purge)')


if __name__ == '__main__':
    params = pika.ConnectionParameters(
        '127.0.0.1', 5672, '/academico',
        pika.PlainCredentials(os.environ['RABBITMQ_DEFAULT_USER'], os.environ['RABBITMQ_DEFAULT_PASS']),
        socket_timeout=5, stack_timeout=10, blocked_connection_timeout=10,
    )
    with pika.BlockingConnection(params) as connection:
        run(connection.channel())
